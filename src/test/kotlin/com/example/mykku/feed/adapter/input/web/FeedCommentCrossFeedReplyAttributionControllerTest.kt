package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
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
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("교차 답글 귀속 - 다른 피드 댓글을 부모로 준 새 답글은 부모 댓글의 피드에 저장되고 그 피드의 댓글 수·삭제를 따른다 (BUG-03)")
class FeedCommentCrossFeedReplyAttributionControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var board: BoardJpaEntity
    private lateinit var parentAuthor: MemberJpaEntity
    private lateinit var replier: MemberJpaEntity
    private lateinit var pathFeed: FeedJpaEntity
    private lateinit var parentFeed: FeedJpaEntity
    private lateinit var parent: FeedCommentJpaEntity

    @BeforeEach
    fun setUpFeeds() {
        board = createAndSaveBoard()
        parentAuthor = createAndSaveMember(memberId = "xparent", email = "xparent@example.com", socialId = "xparent")
        replier = createAndSaveMember(memberId = "xreplier", email = "xreplier@example.com", socialId = "xreplier")
        pathFeed = saveFeed(replier)
        parentFeed = saveFeed(parentAuthor)
        parent = saveComment(parentFeed, parentAuthor, null)
    }

    @Test
    fun `다른 피드 댓글을 부모로 준 새 답글은 같은 200 응답이고 부모 댓글의 피드에 그 댓글의 답글로 저장된다`() {
        val replyId = postReply(pathFeed, parent.id)

        assertThat(storedFeedAndParent(replyId)).containsExactly(parentFeed.id, parent.id)
        comments(parentFeed).body("data.comments[0].replies.id", contains(replyId.toInt()))
        comments(pathFeed).body("data.comments.size()", equalTo(0))
    }

    @Test
    fun `새 교차 답글은 부모 피드의 commentCount에 들고 경로 피드의 commentCount에는 들지 않는다`() {
        postReply(pathFeed, parent.id)

        feedDetail(parentFeed).body("data.commentCount", equalTo(2))
        feedDetail(pathFeed).body("data.commentCount", equalTo(0))
        boardFeeds()
            .body("data.feeds.find { it.id == ${parentFeed.id} }.commentCount", equalTo(2))
            .body("data.feeds.find { it.id == ${pathFeed.id} }.commentCount", equalTo(0))
    }

    @Test
    fun `부모 피드를 지우면 409 C302가 아니라 200이고 새 교차 답글도 함께 지워진다`() {
        postReply(pathFeed, parent.id)

        deleteFeed(parentFeed, parentAuthor).statusCode(200)

        assertThat(feedJpaRepository.existsById(parentFeed.id!!)).isFalse()
        assertThat(feedCommentJpaRepository.count()).isZero()
    }

    @Test
    fun `관리자가 부모 피드를 지워도 200이고 새 교차 답글도 함께 지워진다`() {
        postReply(pathFeed, parent.id)

        RestAssured.given().sessionId(getAdminSessionId())
            .`when`().delete("/admin/api/v1/feeds/{feedId}", parentFeed.id)
            .then().statusCode(200)

        assertThat(feedCommentJpaRepository.count()).isZero()
    }

    @Test
    fun `경로 피드를 지워도 부모 피드에 저장된 새 교차 답글은 남는다`() {
        val replyId = postReply(pathFeed, parent.id)

        deleteFeed(pathFeed, replier).statusCode(200)

        assertThat(storedFeedAndParent(replyId)).containsExactly(parentFeed.id, parent.id)
    }

    @Test
    fun `다른 피드의 답글을 부모로 주면 그 답글의 피드에 저장된다`() {
        val reply = saveComment(parentFeed, parentAuthor, parent)

        val nestedId = postReply(pathFeed, reply.id)

        assertThat(storedFeedAndParent(nestedId)).containsExactly(parentFeed.id, reply.id)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(SameFeedParent::class)
    fun `같은 피드 부모·부모 없음·없는 부모는 지금처럼 경로 피드에 저장된다`(case: SameFeedParent) {
        val sameFeedParent = saveComment(pathFeed, replier, null)

        val replyId = postReply(pathFeed, case.parentIdOf(sameFeedParent))

        assertThat(storedFeedAndParent(replyId)).containsExactly(pathFeed.id, case.storedParentOf(sameFeedParent))
    }

    private fun postReply(feed: FeedJpaEntity, parentCommentId: Long?): Long =
        RestAssured.given()
            .headers(createAuthHeaders(replier.id))
            .contentType(ContentType.JSON)
            .body(Jackson2Mappers.PLAIN.writeValueAsString(CreateFeedCommentRequest(CONTENT, parentCommentId)))
            .`when`().post("/api/v1/feeds/{feedId}/comments", feed.id)
            .then()
            .statusCode(200)
            .body("message", equalTo("댓글이 성공적으로 등록되었습니다."))
            .body("data.replies.size()", equalTo(0))
            .body("data.replyCount", equalTo(0))
            .extract().path<Int>("data.id").toLong()

    private fun storedFeedAndParent(commentId: Long): List<Long?> =
        jdbcTemplate.queryForMap("SELECT feed_id, parent_comment_id FROM feed_comment WHERE id = ?", commentId)
            .let { listOf((it["feed_id"] as Number).toLong(), (it["parent_comment_id"] as Number?)?.toLong()) }

    private fun comments(feed: FeedJpaEntity): ValidatableResponse =
        RestAssured.given().`when`().get("/api/v1/feeds/{feedId}/comments", feed.id).then().statusCode(200)

    private fun feedDetail(feed: FeedJpaEntity): ValidatableResponse =
        RestAssured.given().`when`().get("/api/v1/feeds/{feedId}", feed.id).then().statusCode(200)

    private fun boardFeeds(): ValidatableResponse =
        RestAssured.given().`when`().get("/api/v1/boards/{boardId}/feeds", board.id).then().statusCode(200)

    private fun deleteFeed(feed: FeedJpaEntity, author: MemberJpaEntity): ValidatableResponse =
        RestAssured.given().headers(createAuthHeaders(author.id))
            .`when`().delete("/api/v1/feeds/{feedId}", feed.id)
            .then()

    private fun saveFeed(author: MemberJpaEntity): FeedJpaEntity =
        feedJpaRepository.save(FeedJpaEntity(title = "교차 피드", content = "본문", member = author, board = board))

    private fun saveComment(feed: FeedJpaEntity, author: MemberJpaEntity, parent: FeedCommentJpaEntity?) =
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "부모 댓글", feed = feed, member = author, parentComment = parent)
        )

    enum class SameFeedParent {
        SAME_FEED, NONE, MISSING;

        fun parentIdOf(sameFeedParent: FeedCommentJpaEntity): Long? = when (this) {
            SAME_FEED -> sameFeedParent.id
            NONE -> null
            MISSING -> MISSING_COMMENT_ID
        }

        fun storedParentOf(sameFeedParent: FeedCommentJpaEntity): Long? =
            if (this == SAME_FEED) sameFeedParent.id else null
    }

    private companion object {
        const val CONTENT = "교차 답글"
        const val MISSING_COMMENT_ID = 999_999L
    }
}
