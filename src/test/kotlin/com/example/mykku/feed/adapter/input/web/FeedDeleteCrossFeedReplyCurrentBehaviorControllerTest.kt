package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

/**
 * P34 ①: 피드 삭제의 댓글 정리(FeedCascadeDeleter.deleteComments → deleteAllByFeedId)는 관리자 댓글 삭제(후손 수집)와
 * 합치지 않는다. 그 차이를 고정한다.
 * - 다른 피드의 답글이 이 피드 댓글을 부모로 두면 사용자·관리자 피드 삭제 모두 409 C302이고 전부 롤백된다.
 * - 관리자 댓글 삭제는 다른 피드에 달린 후손과 그 좋아요까지 지운다.
 */
@DisplayName("피드 삭제와 관리자 댓글 삭제의 다른 피드 답글 처리 현재 동작 (P34 ①)")
class FeedDeleteCrossFeedReplyCurrentBehaviorControllerTest : BaseControllerTest() {

    @Autowired private lateinit var feedJpaRepository: FeedJpaRepository
    @Autowired private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository
    @Autowired private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var author: MemberJpaEntity
    private lateinit var feed: FeedJpaEntity
    private lateinit var otherFeed: FeedJpaEntity
    private lateinit var root: FeedCommentJpaEntity
    private lateinit var child: FeedCommentJpaEntity
    private lateinit var crossReply: FeedCommentJpaEntity
    private lateinit var crossGrandchild: FeedCommentJpaEntity
    private lateinit var otherComment: FeedCommentJpaEntity

    @BeforeEach
    fun setUpFixture() {
        author = createAndSaveMember(memberId = "crossauthor", email = "cross@example.com", socialId = "cross")
        val board = createAndSaveBoard()
        feed = feedJpaRepository.save(FeedJpaEntity(title = "지울 피드", content = "본문", member = author, board = board))
        otherFeed = feedJpaRepository.save(
            FeedJpaEntity(title = "다른 피드", content = "본문", member = author, board = board)
        )
        root = saveComment(feed, null)
        child = saveComment(feed, root)
        crossReply = saveComment(otherFeed, root)
        crossGrandchild = saveComment(otherFeed, crossReply)
        otherComment = saveComment(otherFeed, null)
        listOf(root, child, crossReply, crossGrandchild, otherComment).forEach(::likeComment)
        jdbcTemplate.update(
            "INSERT INTO like_feed (member_id, feed_id, created_at, updated_at) VALUES (?, ?, NOW(), NOW())",
            author.id,
            feed.id
        )
    }

    @Test
    @DisplayName("사용자 피드 삭제: 다른 피드 답글이 이 피드 댓글을 부모로 두면 409 C302이고 피드·댓글·좋아요가 모두 남는다")
    fun `사용자 피드 삭제 409`() {
        RestAssured.given().headers(createAuthHeaders(author.id))
            .`when`().delete("/api/v1/feeds/{feedId}", feed.id)
            .then()
            .assertDataIntegrityConflict()

        assertNothingDeleted()
    }

    @Test
    @DisplayName("관리자 피드 삭제: 같은 조건이면 409 C302이고 피드·댓글·좋아요가 모두 남는다")
    fun `관리자 피드 삭제 409`() {
        RestAssured.given().sessionId(getAdminSessionId())
            .`when`().delete("/admin/api/v1/feeds/{feedId}", feed.id)
            .then()
            .assertDataIntegrityConflict()

        assertNothingDeleted()
    }

    @Test
    @DisplayName("관리자 댓글 삭제: 같은 피드 답글과 다른 피드에 달린 후손(답글의 답글 포함), 그 좋아요까지 지우고 다른 댓글·피드는 남긴다")
    fun `관리자 댓글 삭제는 다른 피드 후손까지`() {
        RestAssured.given().sessionId(getAdminSessionId())
            .`when`().delete("/admin/api/v1/feed-comments/{commentId}", root.id)
            .then()
            .statusCode(200)
            .body("message", equalTo("댓글이 삭제되었습니다"))

        assertThat(feedCommentJpaRepository.findAll().map { it.id }).containsExactly(otherComment.id)
        assertThat(commentLikeIds()).containsExactly(otherComment.id)
        assertThat(feedJpaRepository.findAll().map { it.id }).containsExactlyInAnyOrder(feed.id, otherFeed.id)
        assertThat(count("SELECT COUNT(*) FROM like_feed")).isEqualTo(1)
    }

    private fun ValidatableResponse.assertDataIntegrityConflict() {
        val error = CommonErrorCode.DATA_INTEGRITY_VIOLATION
        statusCode(409)
            .body("code", equalTo(error.code))
            .body("message", equalTo(error.message))
    }

    private fun assertNothingDeleted() {
        assertThat(feedJpaRepository.findAll().map { it.id }).containsExactlyInAnyOrder(feed.id, otherFeed.id)
        assertThat(feedCommentJpaRepository.findAll().map { it.id })
            .containsExactlyInAnyOrder(root.id, child.id, crossReply.id, crossGrandchild.id, otherComment.id)
        assertThat(commentLikeIds())
            .containsExactlyInAnyOrder(root.id, child.id, crossReply.id, crossGrandchild.id, otherComment.id)
        assertThat(count("SELECT COUNT(*) FROM like_feed")).isEqualTo(1)
    }

    private fun saveComment(target: FeedJpaEntity, parent: FeedCommentJpaEntity?): FeedCommentJpaEntity =
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "댓글", feed = target, parentComment = parent, member = author)
        )

    private fun likeComment(comment: FeedCommentJpaEntity) {
        jdbcTemplate.update(
            "INSERT INTO like_feed_comment (member_id, feed_comment_id, created_at, updated_at) " +
                "VALUES (?, ?, NOW(), NOW())",
            author.id,
            comment.id
        )
    }

    private fun commentLikeIds(): List<Long?> =
        jdbcTemplate.queryForList("SELECT feed_comment_id FROM like_feed_comment", Long::class.java)

    private fun count(sql: String): Int = jdbcTemplate.queryForObject(sql, Int::class.java)!!
}
