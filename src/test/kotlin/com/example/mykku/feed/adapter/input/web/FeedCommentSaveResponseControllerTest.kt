package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("피드 댓글 저장 경로의 응답 바이트 현재 동작 통합 테스트 - 부모 종류별 작성과 다른 피드 부모 답글 수정 (BUG-03)")
class FeedCommentSaveResponseControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    private lateinit var author: MemberJpaEntity
    private lateinit var pathFeed: FeedJpaEntity
    private lateinit var otherFeed: FeedJpaEntity

    @BeforeEach
    fun setUp() {
        author = createAndSaveMember(memberId = "fcsavebytes", email = "fcsavebytes@example.com")
        val board = createAndSaveBoard()
        pathFeed = saveFeed(board, "경로 피드")
        otherFeed = saveFeed(board, "다른 피드")
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(ParentCase::class)
    @DisplayName("현재 동작 - 부모 없음·같은 피드 댓글·다른 피드 댓글·없는 댓글 id 어느 경우든 작성은 200이고 응답은 두 시각 값만 다른 같은 바이트다")
    fun `현재 동작 - 부모 종류와 관계없이 작성 응답은 같은 바이트다`(parentCase: ParentCase) {
        val parentId = parentIdOf(parentCase)

        val response = postComment(parentId)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.contentType).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        val createdId = response.path<Int>("data.id")
        assertThat(maskedBody(response)).isEqualTo(expectedBody(CREATED_MESSAGE, NEW_CONTENT, createdId))
    }

    @Test
    @DisplayName("현재 동작 - 다른 피드의 댓글을 부모로 둔 답글을 작성자가 수정하면 200이고 응답은 두 시각 값만 다른 같은 바이트다")
    fun `현재 동작 - 다른 피드 댓글을 부모로 둔 답글 수정 응답은 같은 바이트다`() {
        val parent = saveComment(otherFeed, null)
        val reply = saveComment(pathFeed, parent)

        val response = putComment(reply.id!!)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.contentType).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(maskedBody(response)).isEqualTo(expectedBody(UPDATED_MESSAGE, UPDATED_CONTENT, reply.id!!.toInt()))
    }

    private fun parentIdOf(parentCase: ParentCase): Long? = when (parentCase) {
        ParentCase.NONE -> null
        ParentCase.SAME_FEED -> saveComment(pathFeed, null).id
        ParentCase.OTHER_FEED -> saveComment(otherFeed, null).id
        ParentCase.MISSING -> MISSING_COMMENT_ID
    }

    private fun saveFeed(board: BoardJpaEntity, title: String): FeedJpaEntity =
        feedJpaRepository.save(FeedJpaEntity(title = title, content = "내용", member = author, board = board))

    private fun saveComment(feed: FeedJpaEntity, parent: FeedCommentJpaEntity?): FeedCommentJpaEntity =
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "기존 댓글", feed = feed, member = author, parentComment = parent)
        )

    private fun postComment(parentId: Long?): Response =
        RestAssured.given()
            .headers(createAuthHeaders(author.id))
            .contentType(ContentType.JSON)
            .body(mapOf("content" to NEW_CONTENT, "parentCommentId" to parentId))
            .`when`()
            .post("/api/v1/feeds/{feedId}/comments", pathFeed.id)

    private fun putComment(commentId: Long): Response =
        RestAssured.given()
            .headers(createAuthHeaders(author.id))
            .contentType(ContentType.JSON)
            .body(mapOf("content" to UPDATED_CONTENT))
            .`when`()
            .put("/api/v1/feeds/comments/{commentId}", commentId)

    private fun maskedBody(response: Response): String =
        TIMESTAMP.replace(String(response.asByteArray(), UTF_8)) { "\"${it.groupValues[1]}\":\"$MASKED_TIME\"" }

    private fun expectedBody(message: String, content: String, id: Int): String =
        """{"message":"$message","data":{"id":$id,"content":"$content",""" +
            """"author":{"memberId":"${author.memberId}","nickname":"${author.nickname}",""" +
            """"profileImage":"","role":null},"likeCount":0,"isLiked":false,"replies":[],"replyCount":0,""" +
            """"createdAt":"$MASKED_TIME","updatedAt":"$MASKED_TIME"}}"""

    enum class ParentCase { NONE, SAME_FEED, OTHER_FEED, MISSING }

    companion object {
        private const val NEW_CONTENT = "새로 쓴 댓글"
        private const val UPDATED_CONTENT = "수정한 댓글"
        private const val CREATED_MESSAGE = "댓글이 성공적으로 등록되었습니다."
        private const val UPDATED_MESSAGE = "댓글이 성공적으로 수정되었습니다."
        private const val MISSING_COMMENT_ID = 999_999L
        private const val MASKED_TIME = "<TIME>"
        private val TIMESTAMP = Regex(
            "\"(createdAt|updatedAt)\":\"\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,9})?\""
        )
    }
}
