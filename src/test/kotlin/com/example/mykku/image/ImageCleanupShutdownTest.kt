package com.example.mykku.image

import com.example.mykku.config.ImageCleanupAsyncConfig
import com.example.mykku.config.ImageCompensationAsyncConfig
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.DisposableBean
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.util.concurrent.CopyOnWriteArrayList

@DisplayName("ImageCleanupService 종료 순서")
class ImageCleanupShutdownTest {

    @Test
    @DisplayName("실행기가 이미지 저장소 빈보다 먼저 만들어져도 컨텍스트를 닫을 때 남은 삭제를 저장소 빈이 닫히기 전에 끝낸다")
    fun `종료 - 저장소가 닫히기 전에 남은 삭제를 끝낸다`() {
        val events = CopyOnWriteArrayList<String>()

        ApplicationContextRunner()
            .withBean(EarlyExecutorUser::class.java)
            .withBean(RecordingImageUploadService::class.java, { RecordingImageUploadService(events) })
            .withBean(ImageCompensator::class.java)
            .withBean(CommitOutcomePort::class.java, { CommitOutcomePort { CommitOutcome { false } } })
            .withBean(ImageCleanupService::class.java)
            .withUserConfiguration(ImageCleanupAsyncConfig::class.java, ImageCompensationAsyncConfig::class.java)
            .run { context -> commitDeletion(context.getBean(ImageCleanupPort::class.java)) }

        assertThat(events).containsExactly("deleted [$URL]", "closed")
    }

    @Test
    @DisplayName("보상 삭제 실행기가 이미지 저장소 빈보다 먼저 만들어져도 컨텍스트를 닫을 때 남은 보상 삭제를 저장소 빈이 닫히기 전에 끝낸다")
    fun `종료 - 저장소가 닫히기 전에 남은 보상 삭제를 끝낸다`() {
        val events = CopyOnWriteArrayList<String>()

        ApplicationContextRunner()
            .withBean(EarlyCompensationExecutorUser::class.java)
            .withBean(RecordingImageUploadService::class.java, { RecordingImageUploadService(events) })
            .withBean(ImageCompensator::class.java)
            .withBean(CommitOutcomePort::class.java, { CommitOutcomePort { CommitOutcome { false } } })
            .withBean(ImageCleanupService::class.java)
            .withUserConfiguration(ImageCleanupAsyncConfig::class.java, ImageCompensationAsyncConfig::class.java)
            .run { context -> rollbackDeletion(context.getBean(ImageCleanupPort::class.java)) }

        assertThat(events).containsExactly("deleted [$URL]", "closed")
    }

    private fun rollbackDeletion(port: ImageCleanupPort) {
        TransactionSynchronizationManager.initSynchronization()
        TransactionSynchronizationManager.setActualTransactionActive(true)
        try {
            port.deleteOnRollback(listOf(URL))
            TransactionSynchronizationManager.getSynchronizations()
                .forEach { it.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK) }
        } finally {
            TransactionSynchronizationManager.clearSynchronization()
            TransactionSynchronizationManager.setActualTransactionActive(false)
        }
    }

    private fun commitDeletion(port: ImageCleanupPort) {
        TransactionSynchronizationManager.initSynchronization()
        TransactionSynchronizationManager.setActualTransactionActive(true)
        try {
            port.deleteAfterCommit(listOf(URL))
            TransactionSynchronizationManager.getSynchronizations().forEach { it.afterCommit() }
        } finally {
            TransactionSynchronizationManager.clearSynchronization()
            TransactionSynchronizationManager.setActualTransactionActive(false)
        }
    }

    class EarlyExecutorUser(
        @param:Qualifier(ImageCleanupAsyncConfig.EXECUTOR_BEAN_NAME) val executor: ThreadPoolTaskExecutor
    )

    class EarlyCompensationExecutorUser(
        @param:Qualifier(ImageCompensationAsyncConfig.EXECUTOR_BEAN_NAME) val executor: ThreadPoolTaskExecutor
    )

    class RecordingImageUploadService(
        private val events: MutableList<String>
    ) : ImageUploadService by NoOpImageUploadService(), DisposableBean {

        override fun deleteAll(urls: Collection<String>) {
            Thread.sleep(SLOW_DELETE_MILLIS)
            events += "deleted $urls"
        }

        override fun deleteUploaded(urls: Collection<String>) = deleteAll(urls)

        override fun destroy() {
            events += "closed"
        }
    }

    companion object {
        private const val URL = "https://cdn.test.com/feed-images/1.png"
        private const val SLOW_DELETE_MILLIS = 300L
    }
}
