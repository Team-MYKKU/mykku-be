package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.adapter.input.web.dto.CreateFeedCommentRequest
import com.example.mykku.feed.adapter.input.web.dto.UpdateFeedCommentRequest
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.Jackson2Mappers
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("피드 댓글 작성·수정·삭제 규칙 통합 테스트")
class FeedCommentWriteControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val objectMapper = Jackson2Mappers.PLAIN

    private lateinit var board: BoardJpaEntity

    @BeforeEach
    fun setUpBoard() {
        board = createAndSaveBoard()
    }

    @Test
    @DisplayName("댓글 삭제 - 현재 동작: 남의 답글이 달린 내 댓글을 지우면 409 C302로 거부되고 댓글과 답글이 모두 남는다")
    fun `deleteComment - 현재 동작 - 남의 답글이 달린 내 댓글 삭제는 409 C302로 거부되고 두 행이 남는다`() {
        val author = saveMember("cwdelauthor")
        val feed = saveFeed(author)
        val parent = saveComment(feed, author, "부모 댓글")
        val reply = saveComment(feed, saveMember("cwdelreplier"), "남의 답글", parent)

        requestDelete(parent.id!!, createAuthHeaders(author.id))
            .statusCode(409)
            .body("code", equalTo(CommonErrorCode.DATA_INTEGRITY_VIOLATION.code))

        assertThat(reload(parent).content).isEqualTo("부모 댓글")
        assertThat(reload(reply).content).isEqualTo("남의 답글")
        assertThat(reload(reply).parentComment?.id).isEqualTo(parent.id)
    }

    @Test
    @DisplayName("댓글 수정 - 응답의 createdAt은 수정 시각이 아니라 DB에 저장된 처음 작성 시각 그대로다")
    fun `updateComment - 수정 응답의 createdAt은 처음 작성 시각 그대로다`() {
        val author = saveMember("cwcreatedat")
        val comment = saveComment(saveFeed(author), author, "원본 댓글")
        assertThat(jdbcTemplate.update(UPDATE_CREATED_AT, WRITTEN_AT, comment.id)).isEqualTo(1)

        requestUpdate(comment.id!!, createAuthHeaders(author.id))
            .statusCode(200)
            .body("data.content", equalTo(UPDATED_CONTENT))
            .body("data.createdAt", equalTo(WRITTEN_AT_JSON))
    }

    @Test
    @DisplayName("댓글 수정 - 없는 댓글 id면 404 FD002이고 댓글 행이 새로 생기거나 바뀌지 않는다")
    fun `updateComment - 없는 댓글이면 404 FD002이고 댓글 행이 생기거나 바뀌지 않는다`() {
        val member = saveMember("cwupmissing")
        val own = saveComment(saveFeed(member), member, "내 댓글")

        requestUpdate(MISSING_COMMENT_ID, createAuthHeaders(member.id))
            .statusCode(404)
            .body("code", equalTo(FeedErrorCode.FEED_COMMENT_NOT_FOUND.code))

        assertKeptWithAuthor(own, member)
        assertThat(feedCommentJpaRepository.count()).isEqualTo(1)
    }

    @Test
    @DisplayName("댓글 삭제 - 없는 댓글 id면 404 FD002이고 요청자의 다른 댓글은 남는다")
    fun `deleteComment - 없는 댓글이면 404 FD002이고 다른 댓글이 남는다`() {
        val member = saveMember("cwdelmissing")
        val own = saveComment(saveFeed(member), member, "내 댓글")

        requestDelete(MISSING_COMMENT_ID, createAuthHeaders(member.id))
            .statusCode(404)
            .body("code", equalTo(FeedErrorCode.FEED_COMMENT_NOT_FOUND.code))

        assertKeptWithAuthor(own, member)
    }

    @Test
    @DisplayName("답글 생성 - 현재 동작: 없는 parentCommentId를 보내면 200이고 경로 피드 목록에 최상위 댓글로 보인다")
    fun `createComment - 현재 동작 - 없는 parentCommentId로 작성하면 경로 피드의 최상위 댓글이 된다`() {
        val member = saveMember("cwmissing")
        val feed = saveFeed(member)

        val createdId = postComment(feed.id!!, member, MISSING_COMMENT_ID)

        getComments(feed.id!!)
            .body("data.comments.id", contains(createdId))
            .body("data.comments[0].content", equalTo(NEW_CONTENT))
    }

    @Test
    @DisplayName("답글 생성 - 현재 동작: 답글을 부모로 보내면 200이고 목록의 최상위와 replies 어디에도 없지만 피드 상세 commentCount에는 들어간다")
    fun `createComment - 현재 동작 - 답글을 부모로 준 답글은 목록에 보이지 않고 피드 commentCount에는 포함된다`() {
        val member = saveMember("cwnested")
        val feed = saveFeed(member)
        val parent = saveComment(feed, member, "최상위 댓글")
        val reply = saveComment(feed, member, "답글", parent)

        postComment(feed.id!!, member, reply.id)

        getComments(feed.id!!)
            .body("data.comments.id", contains(parent.id!!.toInt()))
            .body("data.comments[0].replies.id", contains(reply.id!!.toInt()))
        getFeedDetail(feed.id!!).body("data.commentCount", equalTo(3))
    }

    @Test
    @DisplayName("답글 생성 - 현재 동작: 다른 피드의 댓글을 부모로 보내면 200이고 응답은 같은 피드 답글과 같은 모양이며 부모 피드 목록의 그 댓글 아래에 보인다")
    fun `createComment - 현재 동작 - 다른 피드 댓글을 부모로 준 답글은 부모 피드 목록에서 그 댓글의 답글로 보인다`() {
        val member = saveMember("cwcross")
        val pathFeed = saveFeed(member)
        val parentFeed = saveFeed(member)
        val parent = saveComment(parentFeed, member, "다른 피드 댓글")

        val createdId = postComment(pathFeed.id!!, member, parent.id)

        getComments(parentFeed.id!!)
            .body("data.comments.id", contains(parent.id!!.toInt()))
            .body("data.comments[0].replies.id", contains(createdId))
            .body("data.comments[0].replyCount", equalTo(1))
    }

    @Test
    @DisplayName("댓글 수정 - 작성자가 탈퇴한 댓글은 피드 작성자와 다른 회원 누구의 토큰으로도 403 FD202이고 내용과 작성자 NULL이 그대로다")
    fun `updateComment - 작성자가 탈퇴한 댓글은 누구도 수정할 수 없고 행이 그대로다`() {
        val feedAuthor = saveMember("cwwdupfeed")
        val comment = saveComment(saveFeed(feedAuthor), null, "탈퇴자 댓글")

        listOf(feedAuthor, saveMember("cwwdupother")).forEach { member ->
            requestUpdate(comment.id!!, createAuthHeaders(member.id))
                .statusCode(403)
                .body("code", equalTo(FeedErrorCode.FEED_COMMENT_FORBIDDEN_ACCESS.code))
        }

        assertKeptWithoutAuthor(comment)
    }

    @Test
    @DisplayName("댓글 삭제 - 작성자가 탈퇴한 댓글은 피드 작성자와 다른 회원 누구의 토큰으로도 403 FD202이고 내용과 작성자 NULL이 그대로다")
    fun `deleteComment - 작성자가 탈퇴한 댓글은 누구도 삭제할 수 없고 행이 그대로다`() {
        val feedAuthor = saveMember("cwwddelfeed")
        val comment = saveComment(saveFeed(feedAuthor), null, "탈퇴자 댓글")

        listOf(feedAuthor, saveMember("cwwddelother")).forEach { member ->
            requestDelete(comment.id!!, createAuthHeaders(member.id))
                .statusCode(403)
                .body("code", equalTo(FeedErrorCode.FEED_COMMENT_FORBIDDEN_ACCESS.code))
        }

        assertKeptWithoutAuthor(comment)
    }

    @Test
    @DisplayName("댓글 수정 - 피드 작성자도 다른 회원이 단 댓글은 수정할 수 없어 403 FD202이고 내용과 작성자가 그대로다")
    fun `updateComment - 피드 작성자는 다른 회원이 단 댓글을 수정할 수 없고 행이 그대로다`() {
        val feedAuthor = saveMember("cwfaupfeed")
        val commenter = saveMember("cwfaupcmt")
        val comment = saveComment(saveFeed(feedAuthor), commenter, "다른 회원 댓글")

        requestUpdate(comment.id!!, createAuthHeaders(feedAuthor.id))
            .statusCode(403)
            .body("code", equalTo(FeedErrorCode.FEED_COMMENT_FORBIDDEN_ACCESS.code))

        assertKeptWithAuthor(comment, commenter)
    }

    @Test
    @DisplayName("댓글 삭제 - 피드 작성자도 다른 회원이 단 댓글은 삭제할 수 없어 403 FD202이고 내용과 작성자가 그대로다")
    fun `deleteComment - 피드 작성자는 다른 회원이 단 댓글을 삭제할 수 없고 행이 그대로다`() {
        val feedAuthor = saveMember("cwfadelfeed")
        val commenter = saveMember("cwfadelcmt")
        val comment = saveComment(saveFeed(feedAuthor), commenter, "다른 회원 댓글")

        requestDelete(comment.id!!, createAuthHeaders(feedAuthor.id))
            .statusCode(403)
            .body("code", equalTo(FeedErrorCode.FEED_COMMENT_FORBIDDEN_ACCESS.code))

        assertKeptWithAuthor(comment, commenter)
    }

    @Test
    @DisplayName("답글 수정 - 남의 답글은 부모 댓글 작성자와 다른 회원 누구의 토큰으로도 403 FD202이고 답글의 내용·작성자·부모가 그대로다")
    fun `updateComment - 부모 댓글 작성자도 다른 회원도 남의 답글을 수정할 수 없고 답글 행이 그대로다`() {
        val parentAuthor = saveMember("cwrpupparent")
        val reply = saveReplyUnder(parentAuthor, saveMember("cwrpupreply"))

        listOf(parentAuthor, saveMember("cwrpupother")).forEach { member ->
            requestUpdate(reply.id!!, createAuthHeaders(member.id))
                .statusCode(403)
                .body("code", equalTo(FeedErrorCode.FEED_COMMENT_FORBIDDEN_ACCESS.code))
        }

        assertReplyKept(reply)
    }

    @Test
    @DisplayName("답글 삭제 - 남의 답글은 부모 댓글 작성자와 다른 회원 누구의 토큰으로도 403 FD202이고 답글의 내용·작성자·부모가 그대로다")
    fun `deleteComment - 부모 댓글 작성자도 다른 회원도 남의 답글을 삭제할 수 없고 답글 행이 그대로다`() {
        val parentAuthor = saveMember("cwrpdelparent")
        val reply = saveReplyUnder(parentAuthor, saveMember("cwrpdelreply"))

        listOf(parentAuthor, saveMember("cwrpdelother")).forEach { member ->
            requestDelete(reply.id!!, createAuthHeaders(member.id))
                .statusCode(403)
                .body("code", equalTo(FeedErrorCode.FEED_COMMENT_FORBIDDEN_ACCESS.code))
        }

        assertReplyKept(reply)
    }

    @Test
    @DisplayName("답글 수정 - 답글을 수정하면 그 답글을 부모로 둔 답글이 있어도 응답의 replies는 비어 있고 replyCount는 0이다")
    fun `updateComment - 답글을 수정한 응답은 replies가 비어 있고 replyCount가 0이다`() {
        val author = saveMember("cwreplyup")
        val feed = saveFeed(author)
        val parent = saveComment(feed, author, "최상위 댓글")
        val reply = saveComment(feed, author, "원래 답글", parent)
        saveComment(feed, author, "답글에 단 답글", reply)

        requestUpdate(reply.id!!, createAuthHeaders(author.id))
            .statusCode(200)
            .body("data.id", equalTo(reply.id!!.toInt()))
            .body("data.content", equalTo(UPDATED_CONTENT))
            .body("data.replies.size()", equalTo(0))
            .body("data.replyCount", equalTo(0))

        assertThat(reload(reply).content).isEqualTo(UPDATED_CONTENT)
        assertThat(reload(reply).parentComment?.id).isEqualTo(parent.id)
    }

    @Test
    @DisplayName("댓글 수정 - 나를 차단한 회원의 답글은 수정 응답의 replies와 replyCount에서 빠진다")
    fun `updateComment - 나를 차단한 회원의 답글은 수정 응답에서 제외된다`() {
        val author = saveMember("cwrevauthor")
        val blocker = saveMember("cwrevblocker")
        val feed = saveFeed(author)
        val comment = saveComment(feed, author, "원본 댓글")
        saveComment(feed, blocker, "나를 차단한 회원 답글", comment)
        val visible = saveComment(feed, saveMember("cwrevreplier"), "보이는 답글", comment)
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocker, blocked = author))

        requestUpdate(comment.id!!, createAuthHeaders(author.id))
            .statusCode(200)
            .body("data.replies.id", contains(visible.id!!.toInt()))
            .body("data.replyCount", equalTo(1))
    }

    @Test
    @DisplayName("댓글 수정 - 토큰 없이 유효한 본문으로 수정하면 401 AU201이고 댓글 내용이 그대로다")
    fun `updateComment - 토큰이 없으면 401 AU201이고 댓글이 바뀌지 않는다`() {
        val author = saveMember("cwnotoken")
        val comment = saveComment(saveFeed(author), author, "원본 댓글")

        requestUpdate(comment.id!!, emptyMap())
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))

        assertThat(reload(comment).content).isEqualTo("원본 댓글")
    }

    private fun saveMember(name: String): MemberJpaEntity =
        createAndSaveMember(memberId = name, email = "$name@example.com", socialId = name)

    private fun saveFeed(author: MemberJpaEntity): FeedJpaEntity =
        feedJpaRepository.save(FeedJpaEntity(title = "테스트 피드", content = "테스트 내용", member = author, board = board))

    private fun saveComment(
        feed: FeedJpaEntity,
        author: MemberJpaEntity?,
        content: String,
        parent: FeedCommentJpaEntity? = null
    ): FeedCommentJpaEntity = feedCommentJpaRepository.save(
        FeedCommentJpaEntity(content = content, feed = feed, member = author, parentComment = parent)
    )

    private fun reload(comment: FeedCommentJpaEntity): FeedCommentJpaEntity =
        feedCommentJpaRepository.findById(comment.id!!).orElseThrow()

    private fun assertKeptWithoutAuthor(comment: FeedCommentJpaEntity) {
        val saved = reload(comment)
        assertThat(saved.content).isEqualTo(comment.content)
        assertThat(saved.member).isNull()
    }

    private fun assertKeptWithAuthor(comment: FeedCommentJpaEntity, author: MemberJpaEntity) {
        val saved = reload(comment)
        assertThat(saved.content).isEqualTo(comment.content)
        assertThat(saved.member?.id).isEqualTo(author.id)
    }

    private fun saveReplyUnder(parentAuthor: MemberJpaEntity, replier: MemberJpaEntity): FeedCommentJpaEntity {
        val feed = saveFeed(parentAuthor)
        val parent = saveComment(feed, parentAuthor, "부모 댓글")
        return saveComment(feed, replier, "남의 답글", parent)
    }

    private fun assertReplyKept(reply: FeedCommentJpaEntity) {
        val saved = reload(reply)
        assertThat(saved.content).isEqualTo(reply.content)
        assertThat(saved.member?.id).isEqualTo(reply.member?.id)
        assertThat(saved.parentComment?.id).isEqualTo(reply.parentComment?.id)
    }

    private fun postComment(feedId: Long, author: MemberJpaEntity, parentCommentId: Long?): Int =
        RestAssured.given()
            .headers(createAuthHeaders(author.id))
            .contentType(ContentType.JSON)
            .body(objectMapper.writeValueAsString(CreateFeedCommentRequest(NEW_CONTENT, parentCommentId)))
        .`when`()
            .post("/api/v1/feeds/{feedId}/comments", feedId)
        .then()
            .statusCode(200)
            .body("message", equalTo("댓글이 성공적으로 등록되었습니다."))
            .body("data.content", equalTo(NEW_CONTENT))
            .body("data.replies.size()", equalTo(0))
            .body("data.replyCount", equalTo(0))
            .extract().path("data.id")

    private fun getComments(feedId: Long): ValidatableResponse =
        RestAssured.given()
        .`when`()
            .get("/api/v1/feeds/{feedId}/comments", feedId)
        .then()
            .statusCode(200)

    private fun getFeedDetail(feedId: Long): ValidatableResponse =
        RestAssured.given()
        .`when`()
            .get("/api/v1/feeds/{feedId}", feedId)
        .then()
            .statusCode(200)

    private fun requestUpdate(commentId: Long, headers: Map<String, String>): ValidatableResponse =
        RestAssured.given()
            .headers(headers)
            .contentType(ContentType.JSON)
            .body(objectMapper.writeValueAsString(UpdateFeedCommentRequest(UPDATED_CONTENT)))
        .`when`()
            .put("/api/v1/feeds/comments/{commentId}", commentId)
        .then()

    private fun requestDelete(commentId: Long, headers: Map<String, String>): ValidatableResponse =
        RestAssured.given()
            .headers(headers)
        .`when`()
            .delete("/api/v1/feeds/comments/{commentId}", commentId)
        .then()

    companion object {
        private const val NEW_CONTENT = "새로 쓴 댓글"
        private const val UPDATED_CONTENT = "수정한 댓글"
        private const val MISSING_COMMENT_ID = 999_999L
        private const val UPDATE_CREATED_AT = "UPDATE feed_comment SET created_at = ? WHERE id = ?"
        private const val WRITTEN_AT_JSON = "2026-01-01T09:00:00"
        private val WRITTEN_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
    }
}
