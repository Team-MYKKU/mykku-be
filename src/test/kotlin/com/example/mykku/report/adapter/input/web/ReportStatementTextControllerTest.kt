package com.example.mykku.report.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.report.domain.vo.ReportReason
import com.example.mykku.report.domain.vo.ReportTargetType
import com.example.mykku.util.SqlShapes
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders

@DisplayName(
    "신고 SQL 문장 - 신고 생성의 중복 검사·저장과 어드민 신고 상세의 조회·피신고자 누적 신고 수는 지금 SQL 그대로다 " +
        "(READ-15 이름 변경 기준)"
)
class ReportStatementTextControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    private lateinit var reporter: MemberJpaEntity
    private var feedId = 0L

    @BeforeEach
    fun setUp() {
        reporter = createAndSaveMember(memberId = "sqlreporter", email = "sqlreporter@example.com", socialId = "sqlr")
        val author = createAndSaveMember(memberId = "sqlauthor", email = "sqlauthor@example.com", socialId = "sqla")
        val feed = FeedJpaEntity(title = "신고 대상", content = "내용", board = createAndSaveBoard(), member = author)
        feedId = requirePersistedId(feedJpaRepository.save(feed).id, "FeedJpaEntity")
    }

    @Test
    @DisplayName("처음 신고하면 report SQL은 중복 검사 SELECT와 INSERT이고, 같은 신고를 다시 보내면 409이고 중복 검사 SELECT만 낸다")
    fun `신고 생성의 report SQL`() {
        val first = SqlShapes.capture { postReport().statusCode(201) }
        val second = SqlShapes.capture { postReport().statusCode(409) }

        assertThat(reportSql(first)).containsExactly(EXISTS_SQL, INSERT_SQL)
        assertThat(reportSql(second)).containsExactly(EXISTS_SQL)
    }

    @Test
    @DisplayName("어드민 신고 상세의 report SQL은 id 조회, 같은 대상 신고 목록, 피신고자 누적 신고 수 COUNT 순서다")
    fun `어드민 신고 상세의 report SQL`() {
        val reportId = postReport().statusCode(201).extract().jsonPath().getLong("data.id")
        val adminSessionId = getAdminSessionId()

        val sqls = SqlShapes.capture { detailPage(adminSessionId, reportId).statusCode(200) }

        assertThat(reportSql(sqls)).containsExactly(FIND_BY_ID_SQL, FIND_BY_TARGET_SQL, COUNT_BY_TARGET_MEMBER_SQL)
    }

    private fun postReport(): ValidatableResponse =
        RestAssured.given()
            .header(HttpHeaders.AUTHORIZATION, getBearerToken(reporter.id))
            .contentType(ContentType.JSON)
            .body(CreateReportRequest(ReportTargetType.FEED, feedId, ReportReason.SPAM, null))
            .`when`()
            .post("/api/v1/reports")
            .then()

    private fun detailPage(sessionId: String, reportId: Long): ValidatableResponse =
        RestAssured.given()
            .sessionId(sessionId)
            .urlEncodingEnabled(false)
            .`when`()
            .get("/admin/report/$reportId")
            .then()

    private fun reportSql(sqls: List<String>): List<String> = sqls.filter { REPORT_TABLE.containsMatchIn(it) }

    private companion object {
        val REPORT_TABLE = Regex("\\b(from|update|into) report\\b")
        const val EXISTS_SQL = "select rje1_0.id from report rje1_0 " +
            "where rje1_0.reporter_id=? and rje1_0.target_type=? and rje1_0.target_id=? limit ?"
        const val INSERT_SQL = "insert into report (created_at,detail,processed_at,reason,reporter_id,status," +
            "target_id,target_member_id,target_type,updated_at) values (?)"
        const val SELECT_COLUMNS = "select rje1_0.id,rje1_0.created_at,rje1_0.detail,rje1_0.processed_at," +
            "rje1_0.reason,rje1_0.reporter_id,rje1_0.status,rje1_0.target_id,rje1_0.target_member_id," +
            "rje1_0.target_type,rje1_0.updated_at from report rje1_0"
        const val FIND_BY_ID_SQL = "$SELECT_COLUMNS where rje1_0.id=?"
        const val FIND_BY_TARGET_SQL = "$SELECT_COLUMNS where rje1_0.target_type=? and rje1_0.target_id=? " +
            "order by rje1_0.created_at desc,rje1_0.id desc"
        const val COUNT_BY_TARGET_MEMBER_SQL =
            "select count(rje1_0.id) from report rje1_0 where rje1_0.target_member_id=?"
    }
}
