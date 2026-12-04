package com.example.mykku.image

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.RecoverableDataAccessException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import javax.sql.DataSource

@DisplayName("롤백 시 삭제 - 실제 JPA 트랜잭션에서 커밋 호출 실패(결과 모름)만 남기고 본문·플러시 실패 롤백은 지운다 (BUG-22)")
class ImageRollbackCommitOutcomeTest : BaseControllerTest() {

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var imageCleanupPort: ImageCleanupPort

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    @Test
    fun `COMMIT을 보내는 연결이 끊겨 커밋됐는지 알 수 없으면 원래 예외를 내고 이미지를 지우지 않으며 WARN을 남긴다`() {
        val (failure, warnings) = runRegistering { createAndSaveBoard(); killOwnConnection() }

        assertThat(failure).isInstanceOf(RecoverableDataAccessException::class.java)
        assertThat(warnings).containsExactly("커밋 호출이 실패해 커밋됐는지 알 수 없어 이미지 1개를 남깁니다: urls=[$URL]")
        assertThat(testImageUploadService.deletedUrls).isEmpty()
    }

    @Test
    fun `커밋 플러시가 실패해 롤백되면 이미지를 지운다`() {
        val (failure, _) = runRegistering { createAndSaveBoard().title = "x".repeat(TOO_LONG) }

        assertThat(failure).isInstanceOf(DataIntegrityViolationException::class.java)
        assertThat(testImageUploadService.deletedUrls).containsExactly(URL)
        assertThat(boardRows()).isZero()
    }

    @Test
    fun `본문 예외로 롤백되면 이미지를 지우고 커밋되면 지우지 않는다`() {
        val (failure, _) = runRegistering { createAndSaveBoard(); error("본문 실패") }
        val deletedAfterRollback = testImageUploadService.deletedUrls
        val (committed, _) = runRegistering { createAndSaveBoard() }

        assertThat(failure).isInstanceOf(IllegalStateException::class.java)
        assertThat(deletedAfterRollback).containsExactly(URL)
        assertThat(committed).isNull()
        assertThat(testImageUploadService.deletedUrls).containsExactly(URL)
    }

    private fun runRegistering(body: () -> Unit): Pair<Throwable?, List<String>> =
        LogCapture(ImageCleanupService::class.java).use { logs ->
            val failure = runCatching {
                TransactionTemplate(transactionManager).executeWithoutResult {
                    imageCleanupPort.deleteOnRollback(listOf(URL))
                    body()
                }
            }.exceptionOrNull()
            failure to logs.messages(Level.WARN)
        }

    private fun killOwnConnection() {
        val connectionId = jdbcTemplate.queryForObject("SELECT CONNECTION_ID()", Long::class.java)
        dataSource.connection.use { killer -> killer.createStatement().use { it.execute("KILL $connectionId") } }
    }

    private fun boardRows(): Int = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM board", Int::class.java)!!

    private companion object {
        const val URL = "https://test-bucket.s3.amazonaws.com/feed-images/rollback-outcome.jpg"
        const val TOO_LONG = 70_000
    }
}
