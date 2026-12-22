package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.report.adapter.input.web.ProcessReportRequest
import com.example.mykku.report.adapter.output.persistence.entity.ReportJpaEntity
import com.example.mykku.report.adapter.output.persistence.repository.ReportJpaRepository
import com.example.mykku.report.domain.vo.ReportReason
import com.example.mykku.report.domain.vo.ReportStatus
import com.example.mykku.report.domain.vo.ReportTargetType
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.LockWaits
import com.example.mykku.util.MultipartParts.image
import com.example.mykku.util.MultipartParts.text
import com.example.mykku.util.PooledLockWaitTimeout
import com.example.mykku.util.RowLockBlocker
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@Timeout(value = 60, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
@DisplayName("어드민 쓰기 잠금 대기 상한 - innodb_lock_wait_timeout을 넘긴 대기는 지금 바이트대로 409 C301이고 아무것도 바꾸지 않는다 (BUG-13·15·47·53·57)")
class AdminLockWaitTimeoutTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var reportJpaRepository: ReportJpaRepository

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @Test
    fun `콘테스트 행을 다른 연결이 쥐고 있으면 수상자 지정은 409 C301이고 수상 행을 남기지 않는다`() {
        val contestId = saveContest()
        val participationId = participate(contestId)

        val response = whileRowLocked("contest", contestId) { postContestWinners(contestId, participationId) }

        ErrorResponseBytes.assertExact(response, CommonErrorCode.RESOURCE_LOCK_CONFLICT)
        assertThat(count("SELECT COUNT(*) FROM contest_winner")).isZero()
        assertThat(status("contest", contestId)).isEqualTo("ACTIVE")
    }

    @Test
    fun `콘테스트 행을 다른 연결이 쥐고 있으면 수정은 409 C301이고 제목을 바꾸지 않으며 올린 이미지를 지운다`() {
        val contestId = saveContest()

        val response = whileRowLocked("contest", contestId) { putContestWithNewImage(contestId) }

        ErrorResponseBytes.assertExact(response, CommonErrorCode.RESOURCE_LOCK_CONFLICT)
        assertThat(title("contest", contestId)).isEqualTo(TITLE)
        assertThat(awaitDeletedImageUrls()).containsExactlyElementsOf(testImageUploadService.uploadedUrls)
    }

    @Test
    fun `이벤트 행을 다른 연결이 쥐고 있으면 당첨자 지정은 409 C301이고 참여·당첨 행을 남기지 않는다`() {
        val eventId = saveEvent()
        val winner = createAndSaveMember(memberId = "winner", email = "winner@example.com", socialId = "winner")

        val response = whileRowLocked("event", eventId) { putEventWinners(eventId, winner.memberId!!) }

        ErrorResponseBytes.assertExact(response, CommonErrorCode.RESOURCE_LOCK_CONFLICT)
        assertThat(count("SELECT COUNT(*) FROM event_participation") + count("SELECT COUNT(*) FROM event_winner"))
            .isZero()
        assertThat(status("event", eventId)).isEqualTo("ACTIVE")
    }

    @Test
    fun `이벤트 행을 다른 연결이 쥐고 있으면 수정은 409 C301이고 제목을 바꾸지 않으며 올린 이미지를 지운다`() {
        val eventId = saveEvent()

        val response = whileRowLocked("event", eventId) { putEventWithNewImage(eventId) }

        ErrorResponseBytes.assertExact(response, CommonErrorCode.RESOURCE_LOCK_CONFLICT)
        assertThat(title("event", eventId)).isEqualTo(TITLE)
        assertThat(awaitDeletedImageUrls()).containsExactlyElementsOf(testImageUploadService.uploadedUrls)
    }

    @Test
    fun `신고 행을 다른 연결이 쥐고 있으면 처리는 409 C301이고 PENDING 그대로다`() {
        val reportId = saveReport()

        val response = whileRowLocked("report", reportId) { patchReport(reportId) }

        ErrorResponseBytes.assertExact(response, CommonErrorCode.RESOURCE_LOCK_CONFLICT)
        assertThat(status("report", reportId)).isEqualTo(ReportStatus.PENDING.name)
    }

    @Test
    fun `같은 날짜 잠금을 다른 연결이 쥐고 있으면 하루덕담 생성은 409 C301이고 행을 남기지 않는다`() {
        val response = whileDateLocked(DATE) { postDailyMessage(DATE) }

        ErrorResponseBytes.assertExact(response, CommonErrorCode.RESOURCE_LOCK_CONFLICT)
        assertThat(count("SELECT COUNT(*) FROM daily_message")).isZero()
    }

    @Test
    fun `옮겨 갈 날짜의 잠금을 다른 연결이 쥐고 있으면 하루덕담 수정은 409 C301이고 날짜를 바꾸지 않는다`() {
        val messageId = saveDailyMessage(DATE.minusDays(1))

        val response = whileDateLocked(DATE) { putDailyMessage(messageId, DATE) }

        ErrorResponseBytes.assertExact(response, CommonErrorCode.RESOURCE_LOCK_CONFLICT)
        assertThat(dailyMessageDate(messageId)).isEqualTo(DATE.minusDays(1))
    }

    private fun whileRowLocked(table: String, id: Long, request: () -> Response): Response =
        PooledLockWaitTimeout(dataSource, WAIT_SECONDS).use {
            RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
                blocker.lock(table, id)
                request()
            }
        }

    private fun whileDateLocked(date: LocalDate, request: () -> Response): Response =
        PooledLockWaitTimeout(dataSource, WAIT_SECONDS).use {
            RowLockBlocker(dataSource, jdbcTemplate).use { blocker -> holdDateLock(blocker, date, request) }
        }

    private fun holdDateLock(blocker: RowLockBlocker, date: LocalDate, request: () -> Response): Response {
        blocker.execute("SELECT GET_LOCK($DATE_LOCK_NAME, 0)", "$date")
        try {
            return request()
        } finally {
            blocker.execute("SELECT RELEASE_LOCK($DATE_LOCK_NAME)", "$date")
        }
    }

    private fun postContestWinners(contestId: Long, participationId: Long): Response = RestAssured.given()
        .sessionId(adminSessionId)
        .contentType(ContentType.JSON)
        .body(mapOf("winners" to listOf(mapOf("participationId" to participationId, "winnerRank" to 1))))
        .`when`()
        .post("/admin/api/v1/contests/{contestId}/winners", contestId)

    private fun putContestWithNewImage(contestId: Long): Response {
        val parts = listOf(
            text("title", "바뀐 콘테스트"), text("startedAt", "2026-01-01T00:00:00"),
            text("expiredAt", "2026-01-31T00:00:00"), text("tags", TAG), text("_keepImageUrls", "on"),
            image("newImages")
        )
        var spec = RestAssured.given().sessionId(adminSessionId).contentType("multipart/form-data")
        parts.forEach { spec = spec.multiPart(it) }
        return spec.`when`().put("/admin/api/v1/contests/{contestId}", contestId)
    }

    private fun putEventWithNewImage(eventId: Long): Response {
        val parts = listOf(
            text("title", "바뀐 이벤트"), text("startedAt", "2026-01-01T00:00:00"),
            text("expiredAt", "2026-01-31T00:00:00"), text("_keepImageUrls", "on"), image("newImages")
        )
        var spec = RestAssured.given().sessionId(adminSessionId).contentType("multipart/form-data")
        parts.forEach { spec = spec.multiPart(it) }
        return spec.`when`().put("/admin/api/v1/events/{eventId}", eventId)
    }

    private fun putEventWinners(eventId: Long, memberId: String): Response = RestAssured.given()
        .sessionId(adminSessionId)
        .contentType(ContentType.JSON)
        .body(mapOf("memberIds" to listOf(memberId), "dryRun" to false))
        .`when`()
        .put("/admin/api/v1/events/{eventId}/winners", eventId)

    private fun patchReport(reportId: Long): Response = RestAssured.given()
        .sessionId(adminSessionId)
        .contentType(ContentType.JSON)
        .body(ProcessReportRequest(status = ReportStatus.RESOLVED))
        .`when`()
        .patch("/admin/api/v1/reports/{reportId}", reportId)

    private fun postDailyMessage(date: LocalDate): Response = RestAssured.given()
        .sessionId(adminSessionId)
        .contentType(ContentType.JSON)
        .body(mapOf("title" to "덕담", "content" to "내용", "date" to "$date"))
        .`when`()
        .post("/admin/api/v1/dailymessages")

    private fun putDailyMessage(messageId: Long, date: LocalDate): Response = RestAssured.given()
        .sessionId(adminSessionId)
        .contentType(ContentType.JSON)
        .body(mapOf("title" to "덕담", "content" to "내용", "date" to "$date"))
        .`when`()
        .put("/admin/api/v1/dailymessages/{id}", messageId)

    private fun saveDailyMessage(date: LocalDate): Long =
        dailyMessageJpaRepository.save(DailyMessageJpaEntity(title = "덕담", content = "내용", date = date)).id!!

    private fun dailyMessageDate(messageId: Long): LocalDate? =
        jdbcTemplate.queryForObject("SELECT date FROM daily_message WHERE id = ?", LocalDate::class.java, messageId)

    private fun saveContest(): Long {
        val contest = contestJpaRepository.save(
            ContestJpaEntity(title = TITLE, startedAt = STARTED_AT, expiredAt = EXPIRED_AT, thumbnailUrl = THUMBNAIL)
        )
        jdbcTemplate.update(INSERT_TAG, TAG, contest.id)
        return contest.id!!
    }

    private fun participate(contestId: Long): Long {
        val member = createAndSaveMember(memberId = "author", email = "author@example.com", socialId = "author")
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "참여작", content = "내용", member = member, board = createAndSaveBoard())
        )
        val contest = contestJpaRepository.findById(contestId).orElseThrow()
        return contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = member, contest = contest, feed = feed)
        ).id!!
    }

    private fun saveEvent(): Long = eventJpaRepository.save(
        EventJpaEntity(title = TITLE, startedAt = STARTED_AT, expiredAt = EXPIRED_AT, thumbnailUrl = THUMBNAIL)
    ).id!!

    private fun saveReport(): Long {
        val reporter = createAndSaveMember(memberId = "reporter", email = "reporter@example.com", socialId = "reporter")
        val author = createAndSaveMember(memberId = "author", email = "author@example.com", socialId = "author")
        return reportJpaRepository.save(
            ReportJpaEntity(
                reporterPk = reporter.id, targetType = ReportTargetType.FEED, targetId = 1L,
                targetMemberPk = author.id, reason = ReportReason.SPAM, detail = "상세",
                status = ReportStatus.PENDING, processedAt = null
            )
        ).id!!
    }

    private fun count(sql: String): Int = jdbcTemplate.queryForObject(sql, Int::class.java)!!

    private fun status(table: String, id: Long): String? =
        jdbcTemplate.queryForObject("SELECT status FROM $table WHERE id = ?", String::class.java, id)

    private fun title(table: String, id: Long): String? =
        jdbcTemplate.queryForObject("SELECT title FROM $table WHERE id = ?", String::class.java, id)

    private companion object {
        const val WAIT_SECONDS = 1
        const val TITLE = "잠금 대상"
        const val TAG = "덕질"
        const val THUMBNAIL = "https://example.com/thumbnail.jpg"
        const val DATE_LOCK_NAME = LockWaits.DAILY_MESSAGE_DATE_LOCK_NAME
        const val INSERT_TAG =
            "INSERT INTO contest_tag (title, contest_id, created_at, updated_at) VALUES (?, ?, NOW(), NOW())"
        val DATE: LocalDate = LocalDate.of(2026, 12, 25)
        val STARTED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 0, 0)
        val EXPIRED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 31, 0, 0)
    }
}
