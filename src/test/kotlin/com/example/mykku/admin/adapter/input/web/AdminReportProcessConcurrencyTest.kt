package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.report.adapter.input.web.ProcessReportRequest
import com.example.mykku.report.adapter.output.persistence.entity.ReportJpaEntity
import com.example.mykku.report.adapter.output.persistence.repository.ReportJpaRepository
import com.example.mykku.report.domain.vo.ReportReason
import com.example.mykku.report.domain.vo.ReportStatus
import com.example.mykku.report.domain.vo.ReportTargetType
import com.example.mykku.report.exception.ReportErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.LockWaits
import com.example.mykku.util.RowLockBlocker
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName("어드민 신고 처리 경합 - 신고 행 잠금으로 차례로 처리해 늦은 쪽은 409 RP302이고 DB에는 먼저 처리한 값이 남는다 (BUG-53)")
class AdminReportProcessConcurrencyTest : BaseControllerTest() {

    @Autowired
    private lateinit var reportJpaRepository: ReportJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private val executor = Executors.newFixedThreadPool(RACERS)
    private lateinit var lockWaits: LockWaits
    private lateinit var adminSessionId: String
    private lateinit var reporter: MemberJpaEntity
    private lateinit var author: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        lockWaits = LockWaits(jdbcTemplate).also { it.requirePerformanceSchema() }
        fillConnectionPool(RACERS + 2)
        reporter = createAndSaveMember(memberId = "reporter", email = "reporter@example.com", socialId = "reporter")
        author = createAndSaveMember(memberId = "author", email = "author@example.com", socialId = "author")
        adminSessionId = getAdminSessionId()
    }

    @AfterEach
    fun tearDown() {
        executor.shutdownNow()
    }

    @Test
    fun `다른 처리가 신고를 잡고 있는 동안 온 처리는 그 커밋을 기다렸다가 409 RP302이고 먼저 처리한 값이 남는다`() {
        val decoyId = saveReport(DECOY_TARGET_ID)
        val reportId = saveReport(TARGET_ID)

        val late = RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("report", reportId)
            val request = executor.submit(Callable { patch(reportId, ReportStatus.REJECTED) })
            lockWaits.awaitRowLockWaits(1)
            blocker.execute(PROCESS_FIRST, ReportStatus.RESOLVED.name, FIRST_PROCESSED_AT, FIRST_PROCESSED_AT, reportId)
            blocker.commit()
            request.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

        ErrorResponseBytes.assertExact(late, ReportErrorCode.REPORT_ALREADY_PROCESSED)
        assertThat(row(reportId)).containsExactly(ReportStatus.RESOLVED.name, FIRST_PROCESSED_AT)
        assertThat(row(decoyId)).containsExactly(ReportStatus.PENDING.name, null)
    }

    @Test
    fun `같은 신고의 처리 둘이 겹치면 하나는 200 다른 하나는 409 RP302이고 DB에는 200을 받은 처리 값이 남는다`() {
        val reportId = saveReport(TARGET_ID)

        val responses = raceBehindReportLock(reportId, listOf(ReportStatus.RESOLVED, ReportStatus.REJECTED))

        assertThat(responses.map { it.statusCode }).containsExactlyInAnyOrder(200, 409)
        val rejected = responses.single { it.statusCode == 409 }
        ErrorResponseBytes.assertExact(rejected, ReportErrorCode.REPORT_ALREADY_PROCESSED)
        val processed = responses.single { it.statusCode == 200 }.path<String>("data.status")
        assertThat(row(reportId).first()).isEqualTo(processed)
    }

    private fun raceBehindReportLock(reportId: Long, statuses: List<ReportStatus>): List<Response> =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("report", reportId)
            val requests = statuses.map { status -> executor.submit(Callable { patch(reportId, status) }) }
            lockWaits.awaitRowLockWaits(RACERS)
            blocker.commit()
            requests.map { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
        }

    private fun saveReport(targetId: Long): Long = reportJpaRepository.save(
        ReportJpaEntity(
            reporterPk = reporter.id, targetType = ReportTargetType.FEED, targetId = targetId,
            targetMemberPk = author.id, reason = ReportReason.SPAM, detail = "상세",
            status = ReportStatus.PENDING, processedAt = null
        )
    ).id!!

    private fun patch(reportId: Long, status: ReportStatus): Response = RestAssured.given()
        .sessionId(adminSessionId)
        .contentType(ContentType.JSON)
        .body(ProcessReportRequest(status = status))
        .`when`()
        .patch("/admin/api/v1/reports/{reportId}", reportId)

    private fun row(reportId: Long): List<Any?> = jdbcTemplate.queryForObject(
        "SELECT status, processed_at FROM report WHERE id = ?",
        { rs, _ -> listOf(rs.getString("status"), rs.getObject("processed_at", LocalDateTime::class.java)) },
        reportId
    )!!

    private companion object {
        const val RACERS = 2
        const val TIMEOUT_SECONDS = 30L
        const val TARGET_ID = 7_001L
        const val DECOY_TARGET_ID = 7_002L
        const val PROCESS_FIRST = "UPDATE report SET status = ?, processed_at = ?, updated_at = ? WHERE id = ?"
        val FIRST_PROCESSED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 30, 0)
    }
}
