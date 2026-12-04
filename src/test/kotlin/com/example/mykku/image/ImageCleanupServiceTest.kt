package com.example.mykku.image

import ch.qos.logback.classic.Level
import com.example.mykku.config.ImageCleanupAsyncConfig
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.springframework.core.task.SyncTaskExecutor
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@DisplayName("ImageCleanupService 테스트")
class ImageCleanupServiceTest {

    private val deleteThreads = CopyOnWriteArrayList<String>()
    private val imageUploadService: ImageUploadService = mock()
    private val submitted = AtomicInteger()
    private val executor = ImageCleanupAsyncConfig().imageCleanupExecutor().apply {
        setTaskDecorator { task -> task.also { submitted.incrementAndGet() } }
        initialize()
    }
    private val imageCleanupService = ImageCleanupService(
        imageUploadService, executor, ImageCompensator(SyncTaskExecutor())
    ) { CommitOutcome.UNOBSERVED }

    @AfterEach
    fun tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization()
        }
        TransactionSynchronizationManager.setActualTransactionActive(false)
        executor.shutdown()
    }

    @Test
    @DisplayName("트랜잭션 밖에서 부르면 빈 값과 중복을 빼고 부른 스레드에서 바로 한 번에 지운다")
    fun `트랜잭션 없음 - 부른 스레드에서 즉시 일괄 삭제`() {
        recordDeleteThreads()

        imageCleanupService.deleteAfterCommit(listOf(URL_1, URL_1, " ", URL_2))

        verify(imageUploadService).deleteAll(listOf(URL_1, URL_2))
        verifyNoMoreInteractions(imageUploadService)
        assertThat(deleteThreads).containsExactly(Thread.currentThread().name)
        assertThat(submitted).hasValue(0)
    }

    @Test
    @DisplayName("빈 문자열과 공백만 있는 URL은 지우지 않는다")
    fun `공백 URL만 있음 - 삭제 안 함`() {
        imageCleanupService.deleteAfterCommit(listOf("", " ", "\t\n"))

        verifyNoInteractions(imageUploadService)
    }

    @Test
    @DisplayName("트랜잭션 안에서도 공백 URL은 빼고 커밋한 뒤 나머지만 지운다")
    fun `커밋 - 공백 URL 제외`() {
        startTransaction()

        imageCleanupService.deleteAfterCommit(listOf(" ", "https://a/1.png", ""))
        synchronizations().forEach { it.afterCommit() }
        awaitCleanup()

        verify(imageUploadService).deleteAll(listOf("https://a/1.png"))
        verifyNoMoreInteractions(imageUploadService)
    }

    @Test
    @DisplayName("트랜잭션 안에서 여러 번 불러도 커밋 전에는 맡기지 않고, 커밋 뒤 정리 실행기 스레드에서 한 번에 지운다")
    fun `커밋 - 커밋 뒤 실행기에서 일괄 삭제`() {
        recordDeleteThreads()
        startTransaction()

        imageCleanupService.deleteAfterCommit(listOf(URL_1, URL_2))
        imageCleanupService.deleteAfterCommit(listOf(URL_2, URL_3))
        assertThat(submitted).hasValue(0)
        synchronizations().forEach { it.afterCommit() }
        awaitCleanup()

        verify(imageUploadService).deleteAll(listOf(URL_1, URL_2, URL_3))
        assertThat(submitted).hasValue(1)
        assertThat(deleteThreads.single()).startsWith(ImageCleanupAsyncConfig.THREAD_NAME_PREFIX)
    }

    @Test
    @DisplayName("롤백되면 실행기에 맡기지도 지우지도 않는다")
    fun `롤백 - 삭제 안 함`() {
        startTransaction()

        imageCleanupService.deleteAfterCommit(listOf(URL_1))
        synchronizations().forEach { it.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK) }
        awaitCleanup()

        verify(imageUploadService, never()).deleteAll(any())
        assertThat(submitted).hasValue(0)
    }

    @Test
    @DisplayName("커밋 뒤 삭제가 실패해도 예외를 밖으로 내지 않고 지우려던 이미지 수와 함께 WARN 로그를 남긴다")
    fun `커밋 뒤 삭제 실패 - WARN 로그`() {
        doThrow(IllegalStateException("S3 오류")).whenever(imageUploadService).deleteAll(any())
        startTransaction()
        imageCleanupService.deleteAfterCommit(listOf(URL_1, URL_2))

        val warnings = LogCapture(ImageCleanupService::class.java).use { capture ->
            synchronizations().forEach { it.afterCommit() }
            awaitCleanup()
            capture.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly("이미지 2개를 지우지 못했습니다: urls=[$URL_1, $URL_2]")
    }

    @Test
    @DisplayName("트랜잭션 밖 삭제가 실패해도 예외를 밖으로 내지 않고 WARN 로그를 남긴다")
    fun `트랜잭션 밖 삭제 실패 - WARN 로그`() {
        doThrow(IllegalStateException("S3 오류")).whenever(imageUploadService).deleteAll(any())

        val warnings = LogCapture(ImageCleanupService::class.java).use { capture ->
            imageCleanupService.deleteAfterCommit(listOf(URL_1))
            capture.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly("이미지 1개를 지우지 못했습니다: urls=[$URL_1]")
    }

    @Test
    @DisplayName("실행기가 가득 차 커밋한 스레드에서 바로 지울 때 실패해도 afterCommit은 예외를 내지 않고 WARN 로그를 남긴다")
    fun `포화 - 커밋한 스레드에서 지우다 실패해도 예외 없음`() {
        doAnswer { deleteThreads.add(Thread.currentThread().name).also { error("S3 오류") } }
            .whenever(imageUploadService).deleteAll(any())
        val release = saturateExecutor()
        startTransaction()
        imageCleanupService.deleteAfterCommit(listOf(URL_1))

        val warnings = LogCapture(ImageCleanupService::class.java).use { capture ->
            synchronizations().forEach { it.afterCommit() }
            capture.messages(Level.WARN)
        }

        release.countDown()
        assertThat(deleteThreads).containsExactly(Thread.currentThread().name)
        assertThat(warnings).containsExactly("이미지 1개를 지우지 못했습니다: urls=[$URL_1]")
    }

    @Test
    @DisplayName("소멸될 때 실행기를 닫으며 맡긴 삭제가 끝날 때까지 기다린다")
    fun `소멸 - 남은 삭제를 끝낸 뒤 닫는다`() {
        val release = CountDownLatch(1)
        doAnswer { release.await(10, TimeUnit.SECONDS).also { deleteThreads.add(Thread.currentThread().name) } }
            .whenever(imageUploadService).deleteAll(any())
        startTransaction()
        imageCleanupService.deleteAfterCommit(listOf(URL_1))
        synchronizations().forEach { it.afterCommit() }

        Thread { Thread.sleep(RELEASE_DELAY_MILLIS).also { release.countDown() } }.start()
        imageCleanupService.destroy()

        assertThat(deleteThreads).hasSize(1)
        assertThat(executor.threadPoolExecutor.isTerminated).isTrue()
    }

    private fun saturateExecutor(): CountDownLatch {
        val release = CountDownLatch(1)
        repeat(executor.maxPoolSize + executor.queueCapacity) {
            executor.execute { release.await(10, TimeUnit.SECONDS) }
        }
        return release
    }

    private fun recordDeleteThreads() {
        doAnswer { deleteThreads.add(Thread.currentThread().name) }.whenever(imageUploadService).deleteAll(any())
    }

    private fun awaitCleanup() {
        imageCleanupService.destroy()
    }

    private fun startTransaction() {
        TransactionSynchronizationManager.initSynchronization()
        TransactionSynchronizationManager.setActualTransactionActive(true)
    }

    private fun synchronizations(): List<TransactionSynchronization> {
        return TransactionSynchronizationManager.getSynchronizations()
    }

    companion object {
        private const val URL_1 = "https://cdn.test.com/feed-images/1.png"
        private const val URL_2 = "https://cdn.test.com/feed-images/2.png"
        private const val URL_3 = "https://cdn.test.com/feed-images/3.png"
        private const val RELEASE_DELAY_MILLIS = 300L
    }
}
