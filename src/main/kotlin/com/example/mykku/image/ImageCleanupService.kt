package com.example.mykku.image

import com.example.mykku.config.ImageCleanupAsyncConfig
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager

@Component
class ImageCleanupService(
    private val imageUploadService: ImageUploadService,
    @param:Qualifier(ImageCleanupAsyncConfig.EXECUTOR_BEAN_NAME)
    private val imageCleanupExecutor: ThreadPoolTaskExecutor
) : ImageCleanupPort, DisposableBean {

    override fun deleteAfterCommit(urls: Collection<String>) {
        val targets = urls.filter { it.isNotBlank() }.distinct()
        if (targets.isEmpty()) return
        if (!isInActualTransaction()) {
            deleteQuietly(targets)
            return
        }
        pendingDeletion().add(targets)
    }

    private fun isInActualTransaction(): Boolean {
        return TransactionSynchronizationManager.isSynchronizationActive() &&
            TransactionSynchronizationManager.isActualTransactionActive()
    }

    private fun pendingDeletion(): PendingDeletion {
        val registered = TransactionSynchronizationManager.getSynchronizations().filterIsInstance<PendingDeletion>()
        return registered.firstOrNull()
            ?: PendingDeletion().also(TransactionSynchronizationManager::registerSynchronization)
    }

    override fun destroy() {
        imageCleanupExecutor.shutdown()
    }

    private fun deleteQuietly(urls: List<String>) {
        runCatching { imageUploadService.deleteAll(urls) }
            .onFailure { log.warn("이미지 {}개를 지우지 못했습니다: urls={}", urls.size, urls, it) }
    }

    private inner class PendingDeletion : TransactionSynchronization {
        private val urls = LinkedHashSet<String>()

        fun add(targets: List<String>) {
            urls += targets
        }

        override fun afterCommit() {
            val targets = urls.toList()
            imageCleanupExecutor.execute { deleteQuietly(targets) }
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(ImageCleanupService::class.java)
    }
}
