package com.example.mykku.image

import ch.qos.logback.classic.Level
import com.example.mykku.config.ImageCleanupAsyncConfig
import com.example.mykku.config.ImageCompensationAsyncConfig
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.dao.CannotAcquireLockException
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.TransactionSystemException
import org.springframework.transaction.support.AbstractPlatformTransactionManager
import org.springframework.transaction.support.DefaultTransactionStatus
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@DisplayName("ImageCleanupService.deleteOnRollback - 롤백이 확정된 트랜잭션에서 올린 이미지만 응답 경로 밖에서 지운다 (BUG-22·BUG-30)")
class ImageCleanupRollbackDeletionTest {

    private val deletions = CopyOnWriteArrayList<Pair<List<String>, String>>()
    private val imageUploadService = RecordingDeletes(deletions)
    private val cleanupExecutor = ImageCleanupAsyncConfig().imageCleanupExecutor().apply { initialize() }
    private val compensationExecutor = ImageCompensationAsyncConfig().imageCompensationExecutor().apply { initialize() }
    private var mayHaveCommitted = false
    private val service = ImageCleanupService(
        imageUploadService, cleanupExecutor, ImageCompensator(compensationExecutor)
    ) { CommitOutcome { mayHaveCommitted } }

    @AfterEach
    fun tearDown() {
        imageUploadService.release()
        service.destroy()
    }

    @Test
    fun `본문 예외로 롤백되면 원래 예외 객체가 그대로 나오고 이 트랜잭션이 올린 URL만 보상 삭제 스레드에서 한 번에 지운다`() {
        val failure = FeedException.tagInvalidFormat()

        val thrown = assertThrows<FeedException> {
            inTransaction(FakeTransactionManager()) { service.deleteOnRollback(listOf(URL_1, URL_2)); throw failure }
        }
        service.destroy()

        assertThat(thrown).isSameAs(failure)
        assertThat(deletions.map { it.first }).containsExactly(listOf(URL_1, URL_2))
        assertThat(deletions.single().second).startsWith(ImageCompensationAsyncConfig.THREAD_NAME_PREFIX)
    }

    @Test
    fun `커밋되면 지우지 않고 WARN도 남기지 않는다`() {
        val warnings = LogCapture(ImageCleanupService::class.java).use { logs ->
            inTransaction(FakeTransactionManager()) { service.deleteOnRollback(listOf(URL_1)) }
            logs.messages(Level.WARN)
        }
        service.destroy()

        assertThat(deletions).isEmpty()
        assertThat(warnings).isEmpty()
    }

    @Test
    fun `커밋 예외가 TransactionException이라 STATUS_UNKNOWN이면 지우지 않고 남긴 이미지 수와 URL을 WARN으로 남기며 커밋 예외를 그대로 낸다`() {
        val commitFailure = TransactionSystemException("커밋 결과 모름")

        val (thrown, warnings) = LogCapture(ImageCleanupService::class.java).use { logs ->
            val thrown = assertThrows<TransactionSystemException> {
                inTransaction(FakeTransactionManager(commitFailure)) { service.deleteOnRollback(listOf(URL_1, URL_2)) }
            }
            thrown to logs.messages(Level.WARN)
        }
        service.destroy()

        assertThat(thrown).isSameAs(commitFailure)
        assertThat(deletions).isEmpty()
        assertThat(warnings).containsExactly(
            "Spring이 트랜잭션 결과를 알 수 없다고 알려(STATUS_UNKNOWN) 이미지 2개를 지우지 않고 남깁니다: urls=[$URL_1, $URL_2]"
        )
    }

    @Test
    fun `커밋 단계 실패라도 Hibernate가 롤백을 확인했으면(플러시 교착 등) STATUS_ROLLED_BACK이라 지운다`() {
        val flushFailure = CannotAcquireLockException("Deadlock found when trying to get lock")

        val thrown = assertThrows<CannotAcquireLockException> {
            inTransaction(FakeTransactionManager(flushFailure)) { service.deleteOnRollback(listOf(URL_1)) }
        }
        service.destroy()

        assertThat(thrown).isSameAs(flushFailure)
        assertThat(deletions.map { it.first }).containsExactly(listOf(URL_1))
    }

    @Test
    fun `Hibernate가 롤백을 확인하지 않았으면(COMMIT 호출 실패·커밋 통지·통지 없음) STATUS_ROLLED_BACK이어도 지우지 않고 남기는 URL과 함께 WARN을 남긴다`() {
        mayHaveCommitted = true
        val failure = CannotAcquireLockException("Communications link failure")

        val warnings = LogCapture(ImageCleanupService::class.java).use { logs ->
            runCatching { inTransaction(FakeTransactionManager(failure)) { service.deleteOnRollback(listOf(URL_1)) } }
            logs.messages(Level.WARN)
        }
        service.destroy()

        assertThat(warnings).containsExactly("Hibernate가 롤백을 확인하지 않아 커밋됐을 수 있는 이미지 1개를 남깁니다: urls=[$URL_1]")
        assertThat(deletions).isEmpty()
    }

    @Test
    fun `한 트랜잭션에서 여러 번 불러도 빈 값과 중복을 뺀 URL을 롤백 뒤 한 번에 지운다`() {
        runCatching {
            inTransaction(FakeTransactionManager()) {
                service.deleteOnRollback(listOf(URL_1, " "))
                service.deleteOnRollback(listOf(URL_2, URL_1))
                error("롤백")
            }
        }
        service.destroy()

        assertThat(deletions.map { it.first }).containsExactly(listOf(URL_1, URL_2))
    }

    @Test
    fun `트랜잭션 밖에서 부르면 롤백을 지켜볼 수 없어 지우지 않고 남기는 URL과 함께 WARN을 남긴다`() {
        val warnings = LogCapture(ImageCleanupService::class.java).use { logs ->
            service.deleteOnRollback(listOf(URL_1, ""))
            logs.messages(Level.WARN)
        }
        service.destroy()

        assertThat(warnings).containsExactly("트랜잭션 밖이라 롤백을 지켜볼 수 없어 이미지 1개를 남깁니다: urls=[$URL_1]")
        assertThat(deletions).isEmpty()
    }

    @Test
    fun `S3 삭제가 느려도 롤백 뒤 예외는 삭제를 기다리지 않고 바로 나온다`() {
        imageUploadService.holdDeletes()
        val failure = FeedException.tagInvalidFormat()
        val started = System.nanoTime()

        assertThrows<FeedException> {
            inTransaction(FakeTransactionManager()) { service.deleteOnRollback(listOf(URL_1)); throw failure }
        }
        val elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        assertThat(elapsedMillis).isLessThan(RESPONSE_BUDGET_MILLIS)
        assertThat(deletions).isEmpty()
        imageUploadService.release()
        service.destroy()
        assertThat(deletions.map { it.first }).containsExactly(listOf(URL_1))
    }

    @Test
    fun `보상 삭제 실행기가 가득 차도 원래 예외만 바로 나오고 이 삭제는 버리며 커밋 뒤 정리는 따로 지운다`() {
        val release = saturateCompensation()
        val failure = FeedException.tagInvalidFormat()

        val thrown = assertThrows<FeedException> {
            inTransaction(FakeTransactionManager()) { service.deleteOnRollback(listOf(URL_1)); throw failure }
        }
        inTransaction(FakeTransactionManager()) { service.deleteAfterCommit(listOf(URL_2)) }
        release.countDown()
        service.destroy()

        assertThat(thrown).isSameAs(failure)
        assertThat(deletions).isEmpty()
        assertThat(imageUploadService.afterCommitDeletions).containsExactly(listOf(URL_2))
    }

    private fun saturateCompensation(): CountDownLatch {
        val release = CountDownLatch(1)
        repeat(compensationExecutor.maxPoolSize + compensationExecutor.queueCapacity) {
            compensationExecutor.execute { release.await(10, TimeUnit.SECONDS) }
        }
        return release
    }

    private fun inTransaction(manager: AbstractPlatformTransactionManager, body: () -> Unit) {
        TransactionTemplate(manager).executeWithoutResult { body() }
    }

    private class FakeTransactionManager(private val commitFailure: RuntimeException? = null) :
        AbstractPlatformTransactionManager() {
        override fun doGetTransaction(): Any = Any()

        override fun doBegin(transaction: Any, definition: TransactionDefinition) {}

        override fun doCommit(status: DefaultTransactionStatus) {
            commitFailure?.let { throw it }
        }

        override fun doRollback(status: DefaultTransactionStatus) {}
    }

    private class RecordingDeletes(
        private val deletions: MutableList<Pair<List<String>, String>>
    ) : ImageUploadService by NoOpImageUploadService() {
        val afterCommitDeletions = CopyOnWriteArrayList<List<String>>()

        @Volatile
        private var hold = CountDownLatch(0)

        fun holdDeletes() {
            hold = CountDownLatch(1)
        }

        fun release() {
            hold.countDown()
        }

        override fun deleteAll(urls: Collection<String>) {
            afterCommitDeletions += urls.toList()
        }

        override fun deleteUploaded(urls: Collection<String>) {
            hold.await(10, TimeUnit.SECONDS)
            deletions += urls.toList() to Thread.currentThread().name
        }
    }

    private companion object {
        const val URL_1 = "https://cdn.test.com/feed-images/1.png"
        const val URL_2 = "https://cdn.test.com/feed-images/2.png"
        const val RESPONSE_BUDGET_MILLIS = 3_000L
    }
}
