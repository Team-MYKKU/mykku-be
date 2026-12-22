package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.admin.support.OfficialAccountFixture
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.like.exception.LikeErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.report.exception.ReportErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.MultipartParts
import com.example.mykku.util.UncheckedRowDelete
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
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

@DisplayName("피드는 게시판을 따른다 - 숨김 게시판의 피드·댓글은 피드 id·댓글 id 경로에서 없는 것과 같다(F1~F10·F14)")
class FeedVisibilityLeakControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val rows: FeedFixtureRows by lazy { FeedFixtureRows(jdbcTemplate) }
    private lateinit var general: MemberJpaEntity
    private lateinit var other: MemberJpaEntity
    private lateinit var tester: MemberJpaEntity
    private lateinit var boards: Map<String, Long>
    private lateinit var feeds: Map<String, Long>
    private lateinit var comments: Map<String, Long>
    private lateinit var replies: Map<String, Long>

    @BeforeEach
    fun seed() {
        (1..3).forEach { createAndSaveMember(memberId = "spacer$it", email = "sp$it@example.com", socialId = "sp$it") }
        general = createAndSaveMember(memberId = "general01", email = "general@example.com", socialId = "general")
        other = createAndSaveMember(memberId = "other01", email = "other@example.com", socialId = "other")
        tester = createAndSaveMember(memberId = "tester01", email = "tester@example.com", socialId = "tester")
        markTester(tester.id)
        boards = VISIBILITIES.associateWith { saveBoard(it) }
        feeds = VISIBILITIES.associateWith { rows.feed(boards.getValue(it), general.id) }
        comments = VISIBILITIES.associateWith { rows.comment(feeds.getValue(it), null, general.id) }
        replies = VISIBILITIES.associateWith { rows.comment(feeds.getValue(it), comments.getValue(it), tester.id) }
    }

    @Nested
    @DisplayName("F1·F4 피드 상세·댓글 목록")
    inner class Reads {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = [DETAIL, COMMENTS])
        @DisplayName("비로그인·일반 회원(작성자 본인 포함)은 숨김 게시판 피드에 404 FD001이고, 테스터는 테스터만에 200이며 비공개에는 404다")
        fun `피드 상세와 댓글 목록`(path: String) {
            listOf({ RestAssured.given() }, { asMember(general) }, { asMember(other) }).forEach { viewer ->
                assertThat(viewer().get(path, feeds.getValue(PUBLIC)).statusCode).isEqualTo(200)
                assertFeedNotFound(viewer().get(path, feeds.getValue(TESTER_ONLY)))
                assertFeedNotFound(viewer().get(path, feeds.getValue(PRIVATE)))
            }
            assertThat(asMember(tester).get(path, feeds.getValue(TESTER_ONLY)).statusCode).isEqualTo(200)
            assertFeedNotFound(asMember(tester).get(path, feeds.getValue(PRIVATE)))
        }
    }

    @Nested
    @DisplayName("F2·F3 피드 수정·삭제")
    inner class FeedWrites {

        @Test
        @DisplayName("작성자 본인도 숨김 게시판의 자기 글 수정은 404 FD001이고, 남의 숨김 글도 403이 아니라 404이며 업로드가 없다")
        fun `수정`() {
            listOf(general, other).forEach { member ->
                assertFeedNotFound(patchFeed(member, feeds.getValue(TESTER_ONLY), images = 1))
            }

            assertThat(titleOf(feeds.getValue(TESTER_ONLY))).isEqualTo("글")
            assertThat(testImageUploadService.uploadedUrls).isEmpty()
            assertThat(patchFeed(general, feeds.getValue(PUBLIC), images = 0).statusCode).isEqualTo(200)
        }

        @Test
        @DisplayName("테스터는 테스터만 게시판의 자기 글을 고치고 지운다")
        fun `테스터는 자기 테스터만 글을 고친다`() {
            val testerFeed = rows.feed(boards.getValue(TESTER_ONLY), tester.id)

            assertThat(patchFeed(tester, testerFeed, images = 0).statusCode).isEqualTo(200)
            assertThat(asMember(tester).delete(DETAIL, testerFeed).statusCode).isEqualTo(200)
        }

        @Test
        @DisplayName("작성자 본인도 숨김 게시판의 자기 글 삭제는 404 FD001이고 글이 남으며, 남의 숨김 글도 403이 아니라 404다")
        fun `삭제`() {
            listOf(general, other).forEach { member ->
                assertFeedNotFound(asMember(member).delete(DETAIL, feeds.getValue(PRIVATE)))
            }

            assertThat(count("SELECT COUNT(*) FROM feed WHERE id = ${feeds.getValue(PRIVATE)}")).isEqualTo(1)
        }
    }

    @Nested
    @DisplayName("F5 댓글 작성")
    inner class CreateComment {

        @Test
        @DisplayName("일반 회원은 숨김 게시판 피드에 404 FD001이고 댓글·COMMENT_CREATE가 없으며, 테스터는 테스터만 피드에 쓴다")
        fun `숨김 피드에 댓글`() {
            assertFeedNotFound(postComment(general, feeds.getValue(TESTER_ONLY), null))
            assertFeedNotFound(postComment(tester, feeds.getValue(PRIVATE), null))
            assertThat(commentCount(feeds.getValue(TESTER_ONLY))).isEqualTo(2)
            assertThat(activityCount(general, ActivityType.COMMENT_CREATE)).isZero()

            assertThat(postComment(tester, feeds.getValue(TESTER_ONLY), null).statusCode).isEqualTo(200)
        }

        @Test
        @DisplayName("공개 피드 경로에 숨김 피드의 댓글을 부모로 주면 없는 부모와 같이 경로 피드의 최상위 댓글이 되고 숨김 피드 댓글 수는 그대로다")
        fun `숨김 피드 댓글을 부모로 준 답글`() {
            val response = postComment(general, feeds.getValue(PUBLIC), comments.getValue(TESTER_ONLY))

            assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
            assertThat(rows.commentLink(response.jsonPath().getLong("data.id")))
                .isEqualTo(FeedFixtureRows.CommentLink(feeds.getValue(PUBLIC), null))
            assertThat(commentCount(feeds.getValue(TESTER_ONLY))).isEqualTo(2)
        }

        @Test
        @DisplayName("테스터가 공개 피드 경로에 테스터만 피드의 댓글을 부모로 주면 지금처럼 부모 댓글의 피드에 답글로 저장한다")
        fun `테스터가 볼 수 있는 교차 부모는 지금 동작`() {
            val response = postComment(tester, feeds.getValue(PUBLIC), comments.getValue(TESTER_ONLY))

            assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
            assertThat(rows.commentLink(response.jsonPath().getLong("data.id")))
                .isEqualTo(FeedFixtureRows.CommentLink(feeds.getValue(TESTER_ONLY), comments.getValue(TESTER_ONLY)))
        }
    }

    @Nested
    @DisplayName("F6·F7 댓글 수정·삭제")
    inner class CommentWrites {

        @Test
        @DisplayName("작성자 본인도 숨김 피드의 자기 댓글 수정은 404 FD002이고, 남의 숨김 댓글도 403이 아니라 404다")
        fun `댓글 수정`() {
            assertCommentNotFound(putComment(general, comments.getValue(TESTER_ONLY)))
            assertCommentNotFound(putComment(other, comments.getValue(TESTER_ONLY)))
            assertCommentNotFound(putComment(tester, replies.getValue(PRIVATE)))

            assertThat(contentOf(comments.getValue(TESTER_ONLY))).isEqualTo("댓글")
            assertThat(putComment(tester, replies.getValue(TESTER_ONLY)).statusCode).isEqualTo(200)
        }

        @Test
        @DisplayName("작성자 본인도 숨김 피드의 자기 댓글 삭제는 404 FD002이고 댓글이 남는다")
        fun `댓글 삭제`() {
            assertCommentNotFound(asMember(general).delete(COMMENT, comments.getValue(PRIVATE)))
            assertCommentNotFound(asMember(other).delete(COMMENT, comments.getValue(PRIVATE)))

            assertThat(commentCount(feeds.getValue(PRIVATE))).isEqualTo(2)
            assertThat(asMember(tester).delete(COMMENT, replies.getValue(TESTER_ONLY)).statusCode).isEqualTo(200)
        }
    }

    @Nested
    @DisplayName("F8~F11 피드·댓글 좋아요")
    inner class Likes {

        @Test
        @DisplayName("일반 회원의 숨김 피드 좋아요는 404 FD001이고 행·LIKE_PRESS가 없으며, 테스터는 테스터만 피드에 누른다")
        fun `피드 좋아요`() {
            assertFeedNotFound(asMember(general).post(FEED_LIKE, feeds.getValue(TESTER_ONLY)))
            assertFeedNotFound(asMember(tester).post(FEED_LIKE, feeds.getValue(PRIVATE)))

            assertThat(count("SELECT COUNT(*) FROM like_feed")).isZero()
            assertThat(activityCount(general, ActivityType.LIKE_PRESS)).isZero()
            assertThat(asMember(tester).post(FEED_LIKE, feeds.getValue(TESTER_ONLY)).statusCode).isEqualTo(200)
        }

        @Test
        @DisplayName("일반 회원의 숨김 피드 댓글 좋아요는 404 FD002이고 행이 없으며, 테스터는 테스터만 피드 댓글에 누른다")
        fun `댓글 좋아요`() {
            assertCommentNotFound(asMember(general).post(COMMENT_LIKE, comments.getValue(TESTER_ONLY)))
            assertCommentNotFound(asMember(tester).post(COMMENT_LIKE, comments.getValue(PRIVATE)))

            assertThat(count("SELECT COUNT(*) FROM like_feed_comment")).isZero()
            assertThat(asMember(tester).post(COMMENT_LIKE, comments.getValue(TESTER_ONLY)).statusCode).isEqualTo(200)
        }

        @Test
        @DisplayName("숨기기 전에 누른 좋아요는 다시 누르면 지금처럼 400 LK102·LK103이고, 취소는 지금처럼 된다")
        fun `이미 좋아요와 취소는 그대로`() {
            rows.feedLike(feeds.getValue(TESTER_ONLY), general.id)
            rows.commentLike(comments.getValue(TESTER_ONLY), general.id)

            ErrorResponseBytes.assertExact(
                asMember(general).post(FEED_LIKE, feeds.getValue(TESTER_ONLY)), LikeErrorCode.LIKE_FEED_ALREADY_LIKED
            )
            ErrorResponseBytes.assertExact(
                asMember(general).post(COMMENT_LIKE, comments.getValue(TESTER_ONLY)),
                LikeErrorCode.LIKE_FEED_COMMENT_ALREADY_LIKED
            )
            assertThat(asMember(general).delete(FEED_LIKE, feeds.getValue(TESTER_ONLY)).statusCode).isEqualTo(200)
            assertThat(asMember(general).delete(COMMENT_LIKE, comments.getValue(TESTER_ONLY)).statusCode).isEqualTo(200)
        }
    }

    @Nested
    @DisplayName("F14 신고")
    inner class Reports {

        @Test
        @DisplayName("자기 숨김 글·댓글 신고는 400 RP101이 아니라 404 RP002이고, 남의 숨김 글도 404이며 신고 행이 없다")
        fun `숨김 대상 신고`() {
            assertReportNotFound(report(general, "FEED", feeds.getValue(TESTER_ONLY)))
            assertReportNotFound(report(general, "FEED_COMMENT", comments.getValue(TESTER_ONLY)))
            assertReportNotFound(report(other, "FEED", feeds.getValue(PRIVATE)))
            assertReportNotFound(report(tester, "FEED_COMMENT", comments.getValue(PRIVATE)))

            assertThat(count("SELECT COUNT(*) FROM report")).isZero()
        }

        @Test
        @DisplayName("테스터는 테스터만 게시판의 남의 글·댓글을 신고한다")
        fun `테스터는 신고한다`() {
            assertThat(report(tester, "FEED", feeds.getValue(TESTER_ONLY)).statusCode).isEqualTo(201)
            assertThat(report(tester, "FEED_COMMENT", comments.getValue(TESTER_ONLY)).statusCode).isEqualTo(201)
        }
    }

    @Nested
    @DisplayName("고아 행(외래 키 검사를 끄고 게시판을 지운 피드)")
    inner class Orphans {

        @Test
        @DisplayName("게시판이 없는 피드는 지금처럼 보인다 - 상세는 404 BO001, 댓글 목록·좋아요·댓글 수정·삭제는 200")
        fun `고아 피드는 지금 동작`() {
            val orphanFeed = rows.feed(boards.getValue(PUBLIC), general.id)
            val orphanComment = rows.comment(orphanFeed, null, general.id)
            UncheckedRowDelete(jdbcTemplate).delete("board", boards.getValue(PUBLIC))

            ErrorResponseBytes.assertExact(asMember(general).get(DETAIL, orphanFeed), BoardErrorCode.BOARD_NOT_FOUND)
            assertThat(asMember(general).get(COMMENTS, orphanFeed).statusCode).isEqualTo(200)
            assertThat(asMember(other).post(FEED_LIKE, orphanFeed).statusCode).isEqualTo(200)
            assertThat(putComment(general, orphanComment).statusCode).isEqualTo(200)
            assertThat(asMember(general).delete(DETAIL, orphanFeed).statusCode).isEqualTo(200)
        }
    }

    @Nested
    @DisplayName("어드민은 숨김 게시판 피드도 지금처럼 다룬다")
    inner class Admin {

        @Test
        @DisplayName("어드민 피드 삭제·댓글 삭제·공식 글 수정·게시판 글 상세는 숨김 게시판에서도 200이다")
        fun `어드민 쓰기와 상세`() {
            val session = getAdminSessionId()
            OfficialAccountFixture.insert(jdbcTemplate)
            val officialFeed = rows.feed(boards.getValue(PRIVATE), OfficialAccountFixture.MEMBER_PK)

            assertThat(admin(session).delete("/admin/api/v1/feed-comments/${replies.getValue(PRIVATE)}").statusCode)
                .isEqualTo(200)
            assertThat(adminPatchFeed(session, officialFeed).statusCode).isEqualTo(200)
            admin(session).get("/admin/board/${boards.getValue(PRIVATE)}/feeds/$officialFeed").then().statusCode(200)
            assertThat(admin(session).delete("/admin/api/v1/feeds/${feeds.getValue(TESTER_ONLY)}").statusCode)
                .isEqualTo(200)
        }

        @Test
        @DisplayName("어드민 신고 상세는 숨김 게시판 피드의 게시판 이름을 보이고, 일괄 삭제는 숨김 게시판 글도 지운다")
        fun `어드민 신고 상세와 일괄 삭제`() {
            val session = getAdminSessionId()
            val reportId = saveFeedReport(feeds.getValue(TESTER_ONLY))

            val html = admin(session).get("/admin/report/$reportId").then().statusCode(200).extract().asString()
            val deleted = admin(session).contentType(ContentType.JSON)
                .body(mapOf("feedIds" to listOf(feeds.getValue(PRIVATE))))
                .post("/admin/api/v1/boards/${boards.getValue(PRIVATE)}/feeds/bulk-delete")

            assertThat(html).contains("게시판: $TESTER_ONLY 게시판<").doesNotContain("(알 수 없음)")
            assertThat(deleted.jsonPath().getInt("data.deletedCount")).isEqualTo(1)
            assertThat(count("SELECT COUNT(*) FROM feed WHERE id = ${feeds.getValue(PRIVATE)}")).isZero()
        }
    }

    private fun saveFeedReport(feedId: Long): Long {
        jdbcTemplate.update(INSERT_REPORT, other.id, feedId, general.id)
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM report", Long::class.java)!!
    }

    private fun saveBoard(visibility: String): Long {
        val id = createAndSaveBoard(title = "$visibility 게시판").id!!
        jdbcTemplate.update("UPDATE board SET visibility = ? WHERE id = ?", visibility, id)
        return id
    }

    private fun patchFeed(member: MemberJpaEntity, feedId: Long, images: Int): Response {
        val spec = asMember(member).contentType(ContentType.MULTIPART).multiPart(jsonPart("""{"title":"고친 글"}"""))
        repeat(images) { spec.multiPart(MultipartParts.image("images")) }
        return spec.patch(DETAIL, feedId)
    }

    private fun adminPatchFeed(session: String, feedId: Long): Response = admin(session)
        .contentType(ContentType.MULTIPART).multiPart(jsonPart("""{"title":"공식 수정","content":"본문"}"""))
        .patch("/admin/api/v1/feeds/$feedId")

    private fun postComment(member: MemberJpaEntity, feedId: Long, parentId: Long?): Response =
        asMember(member).contentType(ContentType.JSON)
            .body(mapOf("content" to "새 댓글", "parentCommentId" to parentId)).post(COMMENTS, feedId)

    private fun putComment(member: MemberJpaEntity, commentId: Long): Response =
        asMember(member).contentType(ContentType.JSON).body(mapOf("content" to "고친 댓글")).put(COMMENT, commentId)

    private fun report(member: MemberJpaEntity, targetType: String, targetId: Long): Response =
        asMember(member).contentType(ContentType.JSON)
            .body(mapOf("targetType" to targetType, "targetId" to targetId, "reason" to "SPAM")).post(REPORTS)

    private fun jsonPart(json: String) = MultiPartSpecBuilder(json).controlName("request")
        .mimeType("application/json").charset(Charsets.UTF_8).build()

    private fun titleOf(feedId: Long): String =
        jdbcTemplate.queryForObject("SELECT title FROM feed WHERE id = ?", String::class.java, feedId)!!

    private fun contentOf(commentId: Long): String =
        jdbcTemplate.queryForObject("SELECT content FROM feed_comment WHERE id = ?", String::class.java, commentId)!!

    private fun commentCount(feedId: Long): Long = count("SELECT COUNT(*) FROM feed_comment WHERE feed_id = $feedId")

    private fun count(sql: String): Long = jdbcTemplate.queryForObject(sql, Long::class.java)!!

    private fun activityCount(member: MemberJpaEntity, type: ActivityType): Long = jdbcTemplate.queryForList(
        "SELECT `count` FROM member_activity_count WHERE member_id = ? AND activity_type = ?",
        Long::class.java, member.id, type.name
    ).singleOrNull() ?: 0L

    private fun asMember(member: MemberJpaEntity): RequestSpecification =
        RestAssured.given().headers(createAuthHeaders(member.id))

    private fun admin(session: String): RequestSpecification = RestAssured.given().sessionId(session)

    private fun assertFeedNotFound(response: Response) =
        ErrorResponseBytes.assertExact(response, FeedErrorCode.FEED_NOT_FOUND)

    private fun assertCommentNotFound(response: Response) =
        ErrorResponseBytes.assertExact(response, FeedErrorCode.FEED_COMMENT_NOT_FOUND)

    private fun assertReportNotFound(response: Response) =
        ErrorResponseBytes.assertExact(response, ReportErrorCode.REPORT_TARGET_NOT_FOUND)

    private companion object {
        const val PRIVATE = "PRIVATE"
        const val TESTER_ONLY = "TESTER_ONLY"
        const val PUBLIC = "PUBLIC"
        val VISIBILITIES = listOf(PRIVATE, TESTER_ONLY, PUBLIC)
        const val DETAIL = "/api/v1/feeds/{feedId}"
        const val COMMENTS = "/api/v1/feeds/{feedId}/comments"
        const val COMMENT = "/api/v1/feeds/comments/{commentId}"
        const val FEED_LIKE = "/api/v1/likes/feeds/{feedId}"
        const val COMMENT_LIKE = "/api/v1/likes/feed-comments/{feedCommentId}"
        const val REPORTS = "/api/v1/reports"
        const val INSERT_REPORT = "INSERT INTO report (reporter_id, target_type, target_id, target_member_id, " +
            "reason, status, created_at, updated_at) VALUES (?, 'FEED', ?, ?, 'SPAM', 'PENDING', NOW(6), NOW(6))"
    }
}
