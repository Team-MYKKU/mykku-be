package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.report.domain.vo.ReportTargetType
import com.example.mykku.util.ByteGolden
import com.example.mykku.util.FeedFixtureRows
import io.restassured.RestAssured
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("어드민 신고 상세 HTML 스냅샷 - 대상 종류별 대상 블록·삭제됨·삭제 버튼 data 속성 (MAINT-57 기준)")
class AdminReportDetailHtmlSnapshotTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val rows by lazy { FeedFixtureRows(jdbcTemplate) }
    private lateinit var adminSessionId: String
    private lateinit var reporter: MemberJpaEntity
    private lateinit var author: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        reporter = createAndSaveMember("snapreporter", "신고자", "reporter@example.com", "reporter")
        author = createAndSaveMember("snapauthor", "작성자", "author@example.com", "author")
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(Case::class)
    @DisplayName("신고 상세의 main 영역 HTML은 기준 골든과 같다")
    fun `신고 상세 main HTML`(case: Case) {
        val reportId = report(case.targetType, targetIdOf(case))

        ByteGolden.assertSameDigest("p40a/admin-report-detail-${case.fileName}.html", mainOf(detailPage(reportId)))
    }

    private fun targetIdOf(case: Case): Long = when {
        case.deleted -> MISSING_TARGET_ID
        case.targetType == ReportTargetType.FEED -> awardedFeed()
        case.targetType == ReportTargetType.FEED_COMMENT -> rows.comment(plainFeed(), null, author.id)
        else -> dailyMessageComment()
    }

    private fun awardedFeed(): Long {
        val feedId = plainFeed()
        rows.image(feedId, "reported.jpg")
        val contestId = rows.contest("신고 콘테스트")
        rows.winner(contestId, rows.participation(contestId, feedId, author.id))
        report(ReportTargetType.FEED, feedId, createAndSaveMember("snapother", "다른신고자", "o@example.com", "o").id)
        return feedId
    }

    private fun plainFeed(): Long {
        val feedId = rows.feed(createAndSaveBoard(title = "신고 게시판").id!!, author.id)
        rows.execute("UPDATE feed SET title = ?, content = ? WHERE id = ?", "신고된 피드", "신고된 본문", feedId)
        return feedId
    }

    private fun dailyMessageComment(): Long {
        rows.execute(INSERT_DAILY_MESSAGE, "오늘의 덕담", "덕담 본문", "2026-09-26")
        val dailyMessageId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM daily_message", Long::class.java)!!
        rows.execute(INSERT_DAILY_MESSAGE_COMMENT, "신고된 덕담 댓글", dailyMessageId, author.id)
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM daily_message_comment", Long::class.java)!!
    }

    private fun report(targetType: ReportTargetType, targetId: Long, reporterPk: Long = reporter.id): Long {
        rows.execute(INSERT_REPORT, reporterPk, targetType.name, targetId, author.id, REPORTED_AT)
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM report", Long::class.java)!!
    }

    private fun detailPage(reportId: Long): String {
        val bytes = RestAssured.given().sessionId(adminSessionId).`when`().get("/admin/report/$reportId")
            .then().statusCode(200).extract().asByteArray()
        return String(bytes, UTF_8)
    }

    private fun mainOf(html: String): String =
        html.substring(html.indexOf("<main"), html.indexOf("</main>") + "</main>".length)

    enum class Case(val targetType: ReportTargetType, val deleted: Boolean, val fileName: String) {
        FEED(ReportTargetType.FEED, false, "feed"),
        FEED_COMMENT(ReportTargetType.FEED_COMMENT, false, "feed-comment"),
        DAILY_MESSAGE_COMMENT(ReportTargetType.DAILY_MESSAGE_COMMENT, false, "daily-message-comment"),
        DELETED_FEED(ReportTargetType.FEED, true, "deleted-feed"),
        DELETED_FEED_COMMENT(ReportTargetType.FEED_COMMENT, true, "deleted-feed-comment"),
        DELETED_DAILY_MESSAGE_COMMENT(ReportTargetType.DAILY_MESSAGE_COMMENT, true, "deleted-daily-message-comment")
    }

    private companion object {
        const val MISSING_TARGET_ID = 999_999L
        const val REPORTED_AT = "2001-03-01 10:00:00"
        const val INSERT_REPORT = "INSERT INTO report (reporter_id, target_type, target_id, target_member_id, " +
            "reason, status, created_at, updated_at) VALUES (?, ?, ?, ?, 'SPAM', 'PENDING', ?, NOW(6))"
        const val INSERT_DAILY_MESSAGE = "INSERT INTO daily_message (title, content, date, created_at, updated_at) " +
            "VALUES (?, ?, ?, NOW(6), NOW(6))"
        const val INSERT_DAILY_MESSAGE_COMMENT = "INSERT INTO daily_message_comment (content, like_count, " +
            "daily_message_id, member_id, created_at, updated_at) VALUES (?, 0, ?, ?, NOW(6), NOW(6))"
    }
}
