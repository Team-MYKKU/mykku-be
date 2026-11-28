package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.adapter.input.web.dto.CreateFeedCommentRequest
import com.example.mykku.feed.adapter.output.persistence.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.fasterxml.jackson.databind.ObjectMapper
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

@DisplayName("피드 댓글 작성·수정·삭제 규칙 통합 테스트")
class FeedCommentWriteControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    private val objectMapper = ObjectMapper()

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

    private fun requestDelete(commentId: Long, headers: Map<String, String>): ValidatableResponse =
        RestAssured.given()
            .headers(headers)
        .`when`()
            .delete("/api/v1/feeds/comments/{commentId}", commentId)
        .then()

    companion object {
        private const val NEW_CONTENT = "새로 쓴 댓글"
        private const val MISSING_COMMENT_ID = 999_999L
    }
}
