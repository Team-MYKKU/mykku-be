package com.example.mykku.report.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.ByteGolden
import com.example.mykku.util.FeedFixtureRows
import io.restassured.RestAssured
import io.restassured.http.ContentType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("신고 생성 응답 바이트 현재 동작 - 피신고자 있음·탈퇴, 아이디 없는 신고자 (MAINT-55 기준, createdAt 값만 가림)")
class ReportCreateResponseBytesControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val rows by lazy { FeedFixtureRows(jdbcTemplate) }
    private lateinit var reporter: MemberJpaEntity
    private lateinit var author: MemberJpaEntity
    private var boardId = 0L

    @BeforeEach
    fun setUp() {
        reporter = createAndSaveMember("bytereporter", "신고자", "reporter@example.com", "reporter")
        author = createAndSaveMember("byteauthor", "작성자", "author@example.com", "author")
        boardId = createAndSaveBoard(title = "신고 게시판").id!!
    }

    @Test
    @DisplayName("작성자가 있는 피드를 신고하면 reporterMemberId·targetMemberId가 회원 아이디이고 응답 바이트는 기준 골든과 같다")
    fun `피드 신고 응답 바이트`() {
        val feedId = rows.feed(boardId, author.id)

        val body = post(reporter.id, request("FEED", feedId, "SPAM", "\"광고 도배입니다\""))

        ByteGolden.assertSame("p41a/report-create-feed.json", body)
    }

    @Test
    @DisplayName("작성자가 탈퇴한 피드를 신고하면 targetMemberId가 null이고 응답 바이트는 기준 골든과 같다")
    fun `피신고자 탈퇴 피드 신고 응답 바이트`() {
        val feedId = rows.feed(boardId, author.id)
        withdraw(author)

        val body = post(reporter.id, request("FEED", feedId, "ABUSE", "null"))

        ByteGolden.assertSame("p41a/report-create-withdrawn-target.json", body)
    }

    @Test
    @DisplayName("아이디를 정하지 않은 회원이 작성자가 탈퇴한 댓글을 신고하면 두 아이디가 null이고 응답 바이트는 기준 골든과 같다")
    fun `아이디 없는 신고자의 탈퇴 작성자 댓글 신고 응답 바이트`() {
        val noIdReporter = createAndSaveEmailMember(email = "noid@example.com", password = "pw")
        val commentId = rows.comment(rows.feed(boardId, reporter.id), null, author.id)
        withdraw(author)

        val body = post(noIdReporter.id, request("FEED_COMMENT", commentId, "ETC", "\" 기타 사유 \""))

        ByteGolden.assertSame("p41a/report-create-no-id-reporter-withdrawn-target.json", body)
    }

    private fun request(targetType: String, targetId: Long, reason: String, detail: String): String =
        """{"targetType":"$targetType","targetId":$targetId,"reason":"$reason","detail":$detail}"""

    private fun post(memberPk: Long, json: String): String {
        val bytes = RestAssured.given().headers(createAuthHeaders(memberPk)).contentType(ContentType.JSON).body(json)
            .`when`().post("/api/v1/reports").then().statusCode(201).extract().asByteArray()
        val body = String(bytes, UTF_8)
        assertThat(CREATED_AT.findAll(body).count()).isEqualTo(1)
        return CREATED_AT.replace(body, "\"createdAt\":\"<LDT>\"")
    }

    private companion object {
        val CREATED_AT = Regex(""""createdAt":"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{1,9})?"""")
    }
}
