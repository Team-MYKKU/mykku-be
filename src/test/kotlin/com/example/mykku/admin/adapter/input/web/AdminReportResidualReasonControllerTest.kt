package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.report.domain.vo.ReportStatus
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("어드민 신고 - 지금 enum에 없는 사유(OFF_TOPIC) 신고 행이 남았을 때 어드민 신고 API 현재 동작 (BUG-40)")
class AdminReportResidualReasonControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String
    private var residualReportId: Long = 0

    @BeforeEach
    fun setUp() {
        val reporter = createAndSaveMember(memberId = "reporter", email = "reporter@example.com", socialId = "rep1")
        val author = createAndSaveMember(memberId = "author", email = "author@example.com", socialId = "aut1")
        residualReportId = insertResidualReport(reporter, author)
        adminSessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("현재 동작 - OFF_TOPIC 신고가 든 페이지의 신고 목록 조회는 500 C402이고 신고 행이 그대로다")
    fun `getReports - 현재 동작 - 잔존 사유 신고가 든 페이지 조회는 500 C402이고 행을 바꾸지 않는다`() {
        val rowsBefore = reportRows()

        val response = adminRequest().get("/admin/api/v1/reports")

        assertInternalServerError(response)
        assertThat(reportRows()).isEqualTo(rowsBefore)
    }

    @Test
    @DisplayName("현재 동작 - OFF_TOPIC 신고 처리 요청은 500 C402이고 상태·처리 시각이 그대로다")
    fun `processReport - 현재 동작 - 잔존 사유 신고 처리는 500 C402이고 행을 바꾸지 않는다`() {
        val rowsBefore = reportRows()

        val response = adminRequest()
            .contentType(ContentType.JSON)
            .body(mapOf("status" to ReportStatus.RESOLVED.name))
            .patch("/admin/api/v1/reports/{reportId}", residualReportId)

        assertInternalServerError(response)
        assertThat(reportRows()).isEqualTo(rowsBefore)
    }

    private fun insertResidualReport(reporter: MemberJpaEntity, author: MemberJpaEntity): Long {
        jdbcTemplate.update(INSERT_REPORT, reporter.id, author.id)
        return jdbcTemplate.queryForObject(SELECT_REPORT_ID, Long::class.java)!!
    }

    private fun reportRows(): List<Map<String, Any?>> = jdbcTemplate.queryForList(SELECT_REPORTS)

    private fun adminRequest() = RestAssured.given().sessionId(adminSessionId).`when`()

    private fun assertInternalServerError(response: Response) {
        assertThat(response.statusCode).isEqualTo(500)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(C402_BODY)
    }

    private companion object {
        const val INSERT_REPORT = "INSERT INTO report (reporter_id, target_type, target_id, target_member_id, " +
            "reason, detail, status, processed_at, created_at, updated_at) VALUES (?, 'FEED', 1, ?, 'OFF_TOPIC', " +
            "'게시판 주제와 무관한 글입니다', 'PENDING', NULL, '2026-09-01 10:00:00', '2026-09-01 10:00:00')"
        const val SELECT_REPORT_ID = "SELECT id FROM report WHERE reason = 'OFF_TOPIC'"
        const val SELECT_REPORTS = "SELECT id, reporter_id, target_type, target_id, target_member_id, reason, " +
            "detail, status, processed_at, created_at, updated_at FROM report ORDER BY id"
        val C402_BODY = CommonErrorCode.INTERNAL_SERVER_ERROR
            .let { """{"code":"${it.code}","message":"${it.message}"}""" }
    }
}
