package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.adapter.output.persistence.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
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

    private fun requestDelete(commentId: Long, headers: Map<String, String>): ValidatableResponse =
        RestAssured.given()
            .headers(headers)
        .`when`()
            .delete("/api/v1/feeds/comments/{commentId}", commentId)
        .then()
}
