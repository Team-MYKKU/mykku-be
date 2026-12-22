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
    private val imageCleanupExecutor: ThreadPoolTaskExecutor,
    private val imageCompensator: ImageCompensator,
    private val commitOutcomePort: CommitOutcomePort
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

    override fun deleteOnRollback(urls: Collection<String>) {
        val targets = urls.filter { it.isNotBlank() }.distinct()
        if (targets.isEmpty()) return
        if (!isInActualTransaction()) {
            log.warn(NO_TRANSACTION_TO_WATCH, targets.size, targets)
            return
        }
        rollbackDeletion().add(targets)
    }

    override fun discard(urls: Collection<String>) {
        imageCompensator.deleteLater(urls, imageUploadService::deleteUploaded)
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

    private fun rollbackDeletion(): RollbackDeletion {
        val registered = TransactionSynchronizationManager.getSynchronizations().filterIsInstance<RollbackDeletion>()
        return registered.firstOrNull() ?: RollbackDeletion(commitOutcomePort.watchCurrentTransaction())
            .also(TransactionSynchronizationManager::registerSynchronization)
    }

    override fun destroy() {
        imageCleanupExecutor.shutdown()
        imageCompensator.shutdown()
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

    private inner class RollbackDeletion(private val commitOutcome: CommitOutcome) : TransactionSynchronization {
        private val urls = LinkedHashSet<String>()

        fun add(targets: List<String>) {
            urls += targets
        }

        override fun afterCompletion(status: Int) {
            when (status) {
                TransactionSynchronization.STATUS_ROLLED_BACK -> deleteIfRollbackConfirmed()
                TransactionSynchronization.STATUS_UNKNOWN -> log.warn(OUTCOME_UNKNOWN, urls.size, urls)
            }
        }

        private fun deleteIfRollbackConfirmed() {
            if (commitOutcome.mayHaveCommitted()) return log.warn(ROLLBACK_UNCONFIRMED, urls.size, urls)
            imageCompensator.deleteLater(urls.toList(), imageUploadService::deleteUploaded)
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(ImageCleanupService::class.java)
        private const val NO_TRANSACTION_TO_WATCH = "트랜잭션 밖이라 롤백을 지켜볼 수 없어 이미지 {}개를 남깁니다: urls={}"
        private const val ROLLBACK_UNCONFIRMED = "Hibernate가 롤백을 확인하지 않아 커밋됐을 수 있는 이미지 {}개를 남깁니다: urls={}"
        private const val OUTCOME_UNKNOWN = "Spring이 트랜잭션 결과를 알 수 없다고 알려(STATUS_UNKNOWN) 이미지 {}개를 지우지 않고 남깁니다: urls={}"
    }
}
