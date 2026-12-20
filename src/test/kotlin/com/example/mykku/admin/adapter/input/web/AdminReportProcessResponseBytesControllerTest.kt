package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.time.DomainClock
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.ByteGolden
import com.example.mykku.util.FeedFixtureRows
import io.restassured.RestAssured
import io.restassured.http.ContentType
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId

@DisplayName("어드민 신고 처리 응답 바이트 현재 동작 - 신고자·피신고자 탈퇴 조합, 처리 시각 소수부 (MAINT-55 기준)")
class AdminReportProcessResponseBytesControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val rows by lazy { FeedFixtureRows(jdbcTemplate) }
    private lateinit var adminSessionId: String
    private lateinit var reporter: MemberJpaEntity
    private lateinit var author: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        reporter = createAndSaveMember("bytereporter", "신고자", "reporter@example.com", "reporter")
        author = createAndSaveMember("byteauthor", "작성자", "author@example.com", "author")
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(Case::class)
    @DisplayName("신고를 처리하면 처리 응답 바이트는 기준 골든과 같다(processedAt은 도메인 시각 그대로, createdAt은 저장값)")
    fun `신고 처리 응답 바이트`(case: Case) {
        val reportId = report()
        if (case.reporterWithdrawn) withdraw(reporter)
        if (case.targetWithdrawn) withdraw(author)

        val body = DomainClock.withClock(PROCESSED_CLOCK) { patch(reportId) }

        ByteGolden.assertSame("p41a/admin-report-process-${case.fileName}.json", body)
    }

    private fun report(): Long {
        rows.execute(INSERT_REPORT, reporter.id, author.id, REPORTED_AT)
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM report", Long::class.java)!!
    }

    private fun patch(reportId: Long): String {
        val bytes = RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON)
            .body("""{"status":"RESOLVED"}""")
            .`when`().patch("/admin/api/v1/reports/{reportId}", reportId)
            .then().statusCode(200).extract().asByteArray()
        return String(bytes, UTF_8)
    }

    enum class Case(val reporterWithdrawn: Boolean, val targetWithdrawn: Boolean, val fileName: String) {
        BOTH_PRESENT(false, false, "both-present"),
        REPORTER_WITHDRAWN(true, false, "reporter-withdrawn"),
        TARGET_WITHDRAWN(false, true, "target-withdrawn"),
        BOTH_WITHDRAWN(true, true, "both-withdrawn")
    }

    private companion object {
        const val REPORTED_AT = "2001-03-01 10:00:00.123456"
        const val INSERT_REPORT = "INSERT INTO report (reporter_id, target_type, target_id, target_member_id, " +
            "reason, detail, status, created_at, updated_at) VALUES (?, 'FEED', 10, ?, 'SPAM', '광고 도배입니다', " +
            "'PENDING', ?, NOW(6))"
        val PROCESSED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 18, 9, 30, 0, 987_654_321)
        val PROCESSED_CLOCK: Clock =
            Clock.fixed(PROCESSED_AT.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault())
    }
}
