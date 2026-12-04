package com.example.mykku.image

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.feed.adapter.input.web.dto.CreateFeedRequestDto
import com.example.mykku.feed.application.port.input.CreateFeedUseCase
import com.example.mykku.util.Jackson2Mappers
import com.example.mykku.util.LogCapture
import com.example.mykku.util.MultipartParts
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import jakarta.persistence.EntityManagerFactory
import jakarta.transaction.Status
import jakarta.transaction.Synchronization
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hibernate.HibernateException
import org.hibernate.Session
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.RecoverableDataAccessException
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.orm.jpa.EntityManagerFactoryUtils
import org.springframework.test.util.AopTestUtils
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionTemplate
import javax.sql.DataSource

@DisplayName("롤백 시 삭제 - 실제 JPA 트랜잭션에서 Hibernate가 롤백을 확인했을 때만 지우고 커밋 호출 실패·커밋 통지 뒤 실패는 남긴다 (BUG-22)")
class ImageRollbackCommitOutcomeTest : BaseControllerTest() {

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var imageCleanupPort: ImageCleanupPort

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var createFeedUseCase: CreateFeedUseCase

    @BeforeEach
    fun fillPool() {
        fillConnectionPool(2)
    }

    @Test
    fun `COMMIT을 보내는 연결이 끊겨 커밋됐는지 알 수 없으면 원래 예외를 내고 이미지를 지우지 않으며 WARN을 남긴다`() {
        val (failure, warnings) = runRegistering { createAndSaveBoard(); killOwnConnection() }

        assertThat(failure).isInstanceOf(RecoverableDataAccessException::class.java)
        assertThat(warnings).containsExactly(unconfirmed(listOf(URL)))
        assertThat(testImageUploadService.deletedUrls).isEmpty()
    }

    @Test
    fun `Hibernate가 커밋을 알린 뒤 후처리가 실패해 Spring이 롤백으로 알려도 커밋된 행의 이미지는 지우지 않는다`() {
        val (failure, warnings) = runRegistering { createAndSaveBoard(); failAfterHibernateCompletion() }

        assertThat(failure).isNotNull()
        assertThat(warnings).containsExactly(unconfirmed(listOf(URL)))
        assertThat(testImageUploadService.deletedUrls).isEmpty()
        assertThat(boardRows()).isOne()
    }

    @Test
    fun `앞선 Hibernate 동기화가 던져 완료 통지를 못 받으면 커밋됐을 수 있어 지우지 않는다`() {
        val (failure, warnings) =
            runRegistering(beforeWatching = ::failAfterHibernateCompletion) { createAndSaveBoard() }

        assertThat(failure).isNotNull()
        assertThat(warnings).containsExactly(unconfirmed(listOf(URL)))
        assertThat(testImageUploadService.deletedUrls).isEmpty()
        assertThat(boardRows()).isOne()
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

    @Test
    fun `OSIV 요청 경로의 피드 작성에서도 COMMIT 연결이 끊기면 500 C402 그대로이고 올린 이미지를 지우지 않으며 WARN을 남긴다`() {
        val member = createAndSaveMember()
        val boardId = createAndSaveBoard().id!!

        val warnings = withKillBeforeCommitInFeedCreate {
            LogCapture(ImageCleanupService::class.java).use { logs ->
                postFeedWithTwoImages(member.id, boardId).then().statusCode(500).body("code", equalTo("C402"))
                logs.messages(Level.WARN)
            }
        }

        assertThat(warnings).containsExactly(unconfirmed(testImageUploadService.uploadedUrls))
        assertThat(testImageUploadService.deleteAllCalls).isEmpty()
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM feed", Int::class.java)).isZero()
    }

    private fun runRegistering(beforeWatching: () -> Unit = {}, body: () -> Unit): Pair<Throwable?, List<String>> =
        LogCapture(ImageCleanupService::class.java).use { logs ->
            val failure = runCatching {
                TransactionTemplate(transactionManager).executeWithoutResult {
                    beforeWatching()
                    imageCleanupPort.deleteOnRollback(listOf(URL))
                    body()
                }
            }.exceptionOrNull()
            failure to logs.messages(Level.WARN)
        }

    private fun failAfterHibernateCompletion() {
        val session = EntityManagerFactoryUtils.getTransactionalEntityManager(entityManagerFactory)!!
            .unwrap(Session::class.java)
        session.transaction.registerSynchronization(object : Synchronization {
            override fun beforeCompletion() {}

            override fun afterCompletion(status: Int) {
                if (status == Status.STATUS_COMMITTED) throw HibernateException("커밋 통지 뒤 후처리 실패")
            }
        })
    }

    private fun killOwnConnection() {
        val connectionId = jdbcTemplate.queryForObject("SELECT CONNECTION_ID()", Long::class.java)
        dataSource.connection.use { killer -> killer.createStatement().use { it.execute("KILL $connectionId") } }
    }

    private fun <T> withKillBeforeCommitInFeedCreate(block: () -> T): T {
        val target = AopTestUtils.getUltimateTargetObject<Any>(createFeedUseCase)
        val original = ReflectionTestUtils.getField(target, PUBLISHER_FIELD) as ActivityEventPublisher
        val killing = object : ActivityEventPublisher {
            override fun publish(event: ActivityEvent) {
                original.publish(event)
                killBeforeCommit()
            }
        }
        ReflectionTestUtils.setField(target, PUBLISHER_FIELD, killing)
        try {
            return block()
        } finally {
            ReflectionTestUtils.setField(target, PUBLISHER_FIELD, original)
        }
    }

    private fun killBeforeCommit() {
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun beforeCommit(readOnly: Boolean) = killOwnConnection()
        })
    }

    private fun postFeedWithTwoImages(memberPk: Long, boardId: Long) =
        RestAssured.given()
            .headers(createAuthHeaders(memberPk))
            .contentType(ContentType.MULTIPART)
            .multiPart(
                MultiPartSpecBuilder(feedRequestJson(boardId))
                    .controlName("request").mimeType(MediaType.APPLICATION_JSON_VALUE).charset(Charsets.UTF_8).build()
            )
            .multiPart(MultipartParts.image("images"))
            .multiPart(MultipartParts.image("images"))
            .post("/api/v1/feeds")

    private fun feedRequestJson(boardId: Long): String =
        Jackson2Mappers.PLAIN.writeValueAsString(CreateFeedRequestDto("제목", "내용", boardId))

    private fun unconfirmed(urls: List<String>) =
        "Hibernate가 롤백을 확인하지 않아 커밋됐을 수 있는 이미지 ${urls.size}개를 남깁니다: urls=$urls"

    private fun boardRows(): Int = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM board", Int::class.java)!!

    private companion object {
        const val URL = "https://test-bucket.s3.amazonaws.com/feed-images/rollback-outcome.jpg"
        const val TOO_LONG = 70_000
        const val PUBLISHER_FIELD = "activityEventPublisher"
    }
}
