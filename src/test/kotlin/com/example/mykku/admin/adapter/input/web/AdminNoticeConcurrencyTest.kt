package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.notice.adapter.output.persistence.entity.NoticeJpaEntity
import com.example.mykku.util.NoticeSeedTime.SEED_TIME
import com.example.mykku.notice.adapter.output.persistence.repository.NoticeJpaRepository
import com.example.mykku.notice.domain.vo.NoticeStatus
import com.example.mykku.notice.exception.NoticeErrorCode
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Connection
import java.time.LocalDateTime
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName("어드민 공지사항 쓰기 API 동시성 - 다른 트랜잭션이 행을 잡은 동안 들어온 요청(명세 4.6)")
class AdminNoticeConcurrencyTest : BaseControllerTest() {

    @Autowired
    private lateinit var noticeJpaRepository: NoticeJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        fillConnectionPool(3)
        adminSessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("먼저 게시한 트랜잭션이 커밋하기를 기다린 게시 요청은 200이고, 게시 시각은 먼저 정해진 값 그대로다(COALESCE)")
    fun `겹친 두 게시 - 먼저 정해진 게시 시각`() {
        val id = save(NoticeStatus.DRAFT)

        val firstPublish = "UPDATE notice SET status = 'PUBLISHED', published_at = '$FIRST_PUBLISHED_AT' WHERE id = $id"

        val response = whileRowHeld(firstPublish) {
            request().body("""{"status":"PUBLISHED"}""").patch("$NOTICES/$id/status")
        }

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(LocalDateTime.parse(response.jsonPath().getString("data.publishedAt"))).isEqualTo(FIRST)
        assertThat(publishedAt(id)).isEqualTo(FIRST.toString())
    }

    @Test
    @DisplayName("다른 트랜잭션의 수정을 기다린 게시 요청은 그 수정을 덮어쓰지 않는다(조작마다 자기 컬럼만)")
    fun `수정과 게시가 겹치면 둘 다 남는다`() {
        val id = save(NoticeStatus.DRAFT)

        val firstEdit = "UPDATE notice SET title = '먼저 고친 제목', is_pinned = TRUE WHERE id = $id"

        val response = whileRowHeld(firstEdit) {
            request().body("""{"status":"PUBLISHED"}""").patch("$NOTICES/$id/status")
        }

        assertThat(response.statusCode).isEqualTo(200)
        val stored = noticeJpaRepository.findById(id).orElseThrow()
        assertThat(listOf(stored.title, stored.isPinned, stored.status))
            .containsExactly("먼저 고친 제목", true, NoticeStatus.PUBLISHED)
        assertThat(response.jsonPath().getString("data.title")).isEqualTo("먼저 고친 제목")
    }

    @Test
    @DisplayName("다른 트랜잭션의 삭제를 기다린 수정·게시 요청은 500이 아니라 404 NT001이다")
    fun `처리 중 삭제는 404`() {
        val updateId = save(NoticeStatus.DRAFT)
        val statusId = save(NoticeStatus.PUBLISHED)

        val update = whileRowHeld("DELETE FROM notice WHERE id = $updateId") {
            request().body("""{"title":"새 제목","content":"새 본문","isPinned":false}""").put("$NOTICES/$updateId")
        }
        val status = whileRowHeld("DELETE FROM notice WHERE id = $statusId") {
            request().body("""{"status":"DRAFT"}""").patch("$NOTICES/$statusId/status")
        }

        listOf(update, status).forEach { ErrorResponseBytes.assertExact(it, NoticeErrorCode.NOTICE_NOT_FOUND) }
        assertThat(noticeJpaRepository.count()).isZero()
    }

    private fun whileRowHeld(blockingSql: String, call: () -> Response): Response {
        dataSource.connection.use { blocker ->
            blocker.autoCommit = false
            blocker.createStatement().use { it.executeUpdate(blockingSql) }
            val pending = CompletableFuture.supplyAsync(call)
            awaitLockWait()
            assertThat(pending).isNotDone()
            blocker.commit()
            return pending.get(30, TimeUnit.SECONDS)
        }
    }

    private fun awaitLockWait() {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (waitingLocks() == 0) {
            check(System.nanoTime() < deadline) { "notice 행 잠금을 기다리는 요청이 10초 안에 나타나지 않았습니다" }
            Thread.sleep(20)
        }
    }

    private fun waitingLocks(): Int = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM performance_schema.data_locks " +
            "WHERE OBJECT_SCHEMA = DATABASE() AND OBJECT_NAME = 'notice' AND LOCK_STATUS = 'WAITING'",
        Int::class.java
    )!!

    private fun request() = RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON)

    private fun save(status: NoticeStatus): Long {
        val publishedAt = if (status == NoticeStatus.PUBLISHED) FIRST else null
        val entity = NoticeJpaEntity(
            title = "공지", content = "본문", status = status, isPinned = false, publishedAt = publishedAt,
            createdAt = SEED_TIME, updatedAt = SEED_TIME
        )
        return noticeJpaRepository.save(entity).id!!
    }

    private fun publishedAt(id: Long): String? = jdbcTemplate.queryForObject(
        "SELECT DATE_FORMAT(published_at, '%Y-%m-%dT%H:%i:%s.%f') FROM notice WHERE id = ?",
        String::class.java,
        id
    )

    private companion object {
        const val NOTICES = "/admin/api/v1/notices"
        const val FIRST_PUBLISHED_AT = "2026-12-01 10:00:00.000001"
        val FIRST: LocalDateTime = LocalDateTime.of(2026, 12, 1, 10, 0, 0, 1_000)
    }
}
