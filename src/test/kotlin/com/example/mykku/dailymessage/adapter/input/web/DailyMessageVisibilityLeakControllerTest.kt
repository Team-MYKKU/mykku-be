package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.like.exception.LikeErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.report.exception.ReportErrorCode
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.support.GeneratedKeyHolder
import java.sql.Statement

@DisplayName("하루 덕담 공개 상태 노출 통합 테스트 - 비공개·테스터만 덕담과 그 댓글은 일반 회원·비로그인에게 없는 것과 같다(DM1~DM9)")
class DailyMessageVisibilityLeakControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var general: MemberJpaEntity
    private lateinit var other: MemberJpaEntity
    private lateinit var tester: MemberJpaEntity
    private lateinit var messages: Map<String, Long>
    private lateinit var comments: Map<String, Long>

    @BeforeEach
    fun seed() {
        (1..3).forEach { createAndSaveMember(memberId = "spacer$it", email = "sp$it@example.com", socialId = "sp$it") }
        general = createAndSaveMember(memberId = "general01", email = "general@example.com", socialId = "general")
        other = createAndSaveMember(memberId = "other01", email = "other@example.com", socialId = "other")
        tester = createAndSaveMember(memberId = "tester01", email = "tester@example.com", socialId = "tester")
        markTester(tester.id)
        messages = MESSAGE_ROWS.associate { (name, visibility, date) -> name to saveMessage(name, visibility, date) }
        comments = messages.mapValues { (_, id) -> saveComment(id, general, null) }
    }

    @Nested
    @DisplayName("DM1 목록")
    inner class Listing {

        @Test
        @DisplayName("비로그인·일반 회원은 공개 덕담만 날짜 최신순으로 받고, 꽉 찬 첫 쪽 개수도 공개만 센다")
        fun `공개만`() {
            val expected = listOf("공개2", "공개1").map { messages.getValue(it) }

            assertThat(ids(RestAssured.given(), 20)).containsExactlyElementsOf(expected)
            assertThat(ids(asMember(general), 20)).containsExactlyElementsOf(expected)
            assertThat(list(asMember(general), 1).jsonPath().getLong("data.totalElements")).isEqualTo(2)
            assertThat(list(asMember(general), 1).jsonPath().getInt("data.totalPages")).isEqualTo(2)
        }

        @Test
        @DisplayName("숨긴 덕담을 만들기 전후로 일반 회원의 목록 응답 본문이 같다")
        fun `숨긴 덕담 전후 공개 응답`() {
            jdbcTemplate.update("DELETE FROM daily_message WHERE visibility <> 'PUBLIC'")
            val before = body(list(asMember(general), 20))

            saveMessage("새 테스터만", TESTER_ONLY, "2026-11-20")
            saveMessage("새 비공개", PRIVATE, "2026-11-21")

            assertThat(body(list(asMember(general), 20))).isEqualTo(before)
        }
    }

    @Nested
    @DisplayName("DM1 목록 선택 인증(D5)")
    inner class ListingOptionalAuth {

        @Test
        @DisplayName("유효한 비테스터 토큰은 헤더 없을 때와 같은 응답 본문이다")
        fun `비테스터 토큰은 헤더 없음과 같다`() {
            assertThat(body(list(asMember(general), 20))).isEqualTo(body(list(RestAssured.given(), 20)))
        }

        @Test
        @DisplayName("테스터 토큰은 테스터만 덕담도 날짜 최신순으로 받고 개수에도 넣으며 비공개는 받지 않는다")
        fun `테스터 토큰은 테스터만도 받는다`() {
            val expected = listOf("테스터만", "공개2", "공개1").map { messages.getValue(it) }

            assertThat(ids(asMember(tester), 20)).containsExactlyElementsOf(expected)
            assertThat(list(asMember(tester), 1).jsonPath().getLong("data.totalElements")).isEqualTo(3)
        }
    }

    @Nested
    @DisplayName("DM2·DM3 상세·댓글 목록")
    inner class Reads {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = [DETAIL, COMMENTS])
        @DisplayName("비로그인·일반 회원은 숨긴 덕담에 404 DM001이고, 테스터는 테스터만에 200이며 비공개에는 404다")
        fun `상세와 댓글 목록`(path: String) {
            listOf({ RestAssured.given() }, { asMember(general) }).forEach { viewer ->
                assertThat(viewer().get(path, messages.getValue("공개1")).statusCode).isEqualTo(200)
                assertMessageNotFound(viewer().get(path, messages.getValue("테스터만")))
                assertMessageNotFound(viewer().get(path, messages.getValue("비공개")))
            }
            assertThat(asMember(tester).get(path, messages.getValue("테스터만")).statusCode).isEqualTo(200)
            assertMessageNotFound(asMember(tester).get(path, messages.getValue("비공개")))
        }

        @Test
        @DisplayName("숨긴 덕담 상세는 DAILYMESSAGE_VIEW를 올리지 않는다")
        fun `숨김 상세는 활동 없음`() {
            asMember(general).get(DETAIL, messages.getValue("테스터만"))
            asMember(general).get(DETAIL, messages.getValue("공개1"))

            assertThat(activityCount(general, ActivityType.DAILYMESSAGE_VIEW)).isEqualTo(1)
        }
    }

    @Nested
    @DisplayName("DM4~DM7 댓글 쓰기·좋아요")
    inner class CommentWrites {

        @Test
        @DisplayName("일반 회원은 숨긴 덕담에 댓글을 달면 404 DM001이고 댓글·COMMENT_CREATE가 없으며, 테스터는 테스터만에 단다")
        fun `댓글 작성`() {
            assertMessageNotFound(postComment(general, messages.getValue("테스터만")))
            assertMessageNotFound(postComment(tester, messages.getValue("비공개")))

            assertThat(commentCount(messages.getValue("테스터만"))).isEqualTo(1)
            assertThat(activityCount(general, ActivityType.COMMENT_CREATE)).isZero()
            assertThat(postComment(tester, messages.getValue("테스터만")).statusCode).isEqualTo(200)
        }

        @Test
        @DisplayName("작성자 본인도 숨긴 덕담의 자기 댓글 수정·삭제는 404 DM002이고, 남의 댓글도 403이 아니라 404다")
        fun `댓글 수정과 삭제`() {
            val hidden = comments.getValue("테스터만")

            assertCommentNotFound(putComment(general, hidden))
            assertCommentNotFound(putComment(other, hidden))
            assertCommentNotFound(asMember(general).delete(COMMENT, hidden))
            assertCommentNotFound(asMember(other).delete(COMMENT, hidden))

            assertThat(contentOf(hidden)).isEqualTo("댓글")
            assertThat(commentCount(messages.getValue("테스터만"))).isEqualTo(1)
        }

        @Test
        @DisplayName("일반 회원의 숨긴 덕담 댓글 좋아요는 404 DM002이고 행·LIKE_PRESS가 없으며, 테스터는 누른다")
        fun `댓글 좋아요`() {
            assertCommentNotFound(asMember(general).post(LIKE, comments.getValue("테스터만")))
            assertCommentNotFound(asMember(tester).post(LIKE, comments.getValue("비공개")))

            assertThat(count("SELECT COUNT(*) FROM like_daily_message_comment")).isZero()
            assertThat(activityCount(general, ActivityType.LIKE_PRESS)).isZero()
            assertThat(asMember(tester).post(LIKE, comments.getValue("테스터만")).statusCode).isEqualTo(200)
        }

        @Test
        @DisplayName("숨기기 전에 누른 댓글 좋아요는 다시 누르면 지금처럼 400 LK104이고, 취소는 지금처럼 된다")
        fun `이미 좋아요와 취소는 그대로`() {
            val hidden = comments.getValue("테스터만")
            jdbcTemplate.update(INSERT_LIKE, general.id, hidden)

            ErrorResponseBytes.assertExact(
                asMember(general).post(LIKE, hidden), LikeErrorCode.LIKE_DAILY_MESSAGE_COMMENT_ALREADY_LIKED
            )
            assertThat(asMember(general).delete(LIKE, hidden).statusCode).isEqualTo(200)
        }
    }

    @Nested
    @DisplayName("DM9 신고")
    inner class Reports {

        @Test
        @DisplayName("숨긴 덕담의 자기 댓글 신고는 400 RP101이 아니라 404 RP002이고 신고 행이 없으며, 테스터는 남의 테스터만 댓글을 신고한다")
        fun `숨긴 덕담 댓글 신고`() {
            ErrorResponseBytes.assertExact(
                report(general, comments.getValue("테스터만")), ReportErrorCode.REPORT_TARGET_NOT_FOUND
            )
            ErrorResponseBytes.assertExact(
                report(tester, comments.getValue("비공개")), ReportErrorCode.REPORT_TARGET_NOT_FOUND
            )

            assertThat(count("SELECT COUNT(*) FROM report")).isZero()
            assertThat(report(tester, comments.getValue("테스터만")).statusCode).isEqualTo(201)
        }
    }

    private fun saveMessage(title: String, visibility: String, date: String): Long {
        val keys = GeneratedKeyHolder()
        jdbcTemplate.update({ connection ->
            connection.prepareStatement(INSERT_MESSAGE, Statement.RETURN_GENERATED_KEYS).apply {
                setString(1, title)
                setString(2, date)
                setString(3, visibility)
            }
        }, keys)
        return checkNotNull(keys.key).toLong()
    }

    private fun saveComment(messageId: Long, member: MemberJpaEntity, parentId: Long?): Long {
        val keys = GeneratedKeyHolder()
        jdbcTemplate.update({ connection ->
            connection.prepareStatement(INSERT_COMMENT, Statement.RETURN_GENERATED_KEYS).apply {
                setLong(1, messageId)
                setObject(2, parentId)
                setLong(3, member.id)
            }
        }, keys)
        return checkNotNull(keys.key).toLong()
    }

    private fun ids(viewer: RequestSpecification, size: Int): List<Long> =
        list(viewer, size).jsonPath().getList("data.content.id", Long::class.java)

    private fun list(viewer: RequestSpecification, size: Int): Response {
        val response = viewer.queryParam("date", "2026-12-31").queryParam("size", size).get("/api/v1/daily-messages")
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response
    }

    private fun postComment(member: MemberJpaEntity, messageId: Long): Response =
        asMember(member).contentType(ContentType.JSON).body(mapOf("content" to "새 댓글")).post(COMMENTS, messageId)

    private fun putComment(member: MemberJpaEntity, commentId: Long): Response =
        asMember(member).contentType(ContentType.JSON).body(mapOf("content" to "고친 댓글")).put(COMMENT, commentId)

    private fun report(member: MemberJpaEntity, commentId: Long): Response =
        asMember(member).contentType(ContentType.JSON).body(
            mapOf("targetType" to "DAILY_MESSAGE_COMMENT", "targetId" to commentId, "reason" to "SPAM")
        ).post("/api/v1/reports")

    private fun contentOf(commentId: Long): String = jdbcTemplate.queryForObject(
        "SELECT content FROM daily_message_comment WHERE id = ?", String::class.java, commentId
    )!!

    private fun commentCount(messageId: Long): Long =
        count("SELECT COUNT(*) FROM daily_message_comment WHERE daily_message_id = $messageId")

    private fun count(sql: String): Long = jdbcTemplate.queryForObject(sql, Long::class.java)!!

    private fun activityCount(member: MemberJpaEntity, type: ActivityType): Long = jdbcTemplate.queryForList(
        "SELECT `count` FROM member_activity_count WHERE member_id = ? AND activity_type = ?",
        Long::class.java, member.id, type.name
    ).singleOrNull() ?: 0L

    private fun body(response: Response): String = String(response.asByteArray(), Charsets.UTF_8)

    private fun asMember(member: MemberJpaEntity): RequestSpecification =
        RestAssured.given().headers(createAuthHeaders(member.id))

    private fun assertMessageNotFound(response: Response) =
        ErrorResponseBytes.assertExact(response, DailyMessageErrorCode.DAILY_MESSAGE_NOT_FOUND)

    private fun assertCommentNotFound(response: Response) =
        ErrorResponseBytes.assertExact(response, DailyMessageErrorCode.DAILY_MESSAGE_COMMENT_NOT_FOUND)

    private companion object {
        const val PRIVATE = "PRIVATE"
        const val TESTER_ONLY = "TESTER_ONLY"
        const val PUBLIC = "PUBLIC"
        const val DETAIL = "/api/v1/daily-messages/{id}"
        const val COMMENTS = "/api/v1/daily-messages/{dailyMessageId}/comments"
        const val COMMENT = "/api/v1/daily-messages/comments/{commentId}"
        const val LIKE = "/api/v1/likes/daily-message-comments/{dailyMessageCommentId}"
        const val INSERT_MESSAGE = "INSERT INTO daily_message (title, content, date, visibility, created_at, " +
            "updated_at) VALUES (?, '좋은 하루', ?, ?, NOW(6), NOW(6))"
        const val INSERT_COMMENT = "INSERT INTO daily_message_comment (content, like_count, daily_message_id, " +
            "parent_comment_id, member_id, created_at, updated_at) VALUES ('댓글', 0, ?, ?, ?, NOW(6), NOW(6))"
        const val INSERT_LIKE = "INSERT INTO like_daily_message_comment (member_id, daily_message_comment_id, " +
            "created_at, updated_at) VALUES (?, ?, NOW(6), NOW(6))"
        val MESSAGE_ROWS = listOf(
            Triple("공개1", PUBLIC, "2026-11-01"), Triple("테스터만", TESTER_ONLY, "2026-11-03"),
            Triple("비공개", PRIVATE, "2026-11-04"), Triple("공개2", PUBLIC, "2026-11-02")
        )
    }
}
