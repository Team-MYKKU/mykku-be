package com.example.mykku.feed.adapter.input.web

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.spi.ILoggingEvent
import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.feed.adapter.output.persistence.FeedCommentRepositoryAdapter
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.application.usecase.CreateFeedCommentUseCaseImpl
import com.example.mykku.feed.exception.FeedErrorCode.FEED_COMMENT_CONTENT_TOO_LONG
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.LogCapture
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

@DisplayName("다른 피드 댓글을 부모로 준 답글 저장의 WARN 관측 로그 통합 테스트 (BUG-03)")
class FeedCommentCrossFeedReplyLogControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    private lateinit var author: MemberJpaEntity
    private lateinit var pathFeed: FeedJpaEntity
    private lateinit var otherFeed: FeedJpaEntity

    @BeforeEach
    fun setUp() {
        author = createAndSaveMember(memberId = "fccrosslog", email = "fccrosslog@example.com")
        val board = createAndSaveBoard()
        pathFeed = saveFeed(board, "경로 피드")
        otherFeed = saveFeed(board, "다른 피드")
    }

    @Test
    @DisplayName("다른 피드의 댓글을 부모로 준 답글을 만들면 200이고 부모 피드에 저장하며, 경로 피드·부모 댓글·부모 피드·회원 PK만 담은 스택 없는 WARN 한 줄을 남긴다")
    fun `다른 피드 댓글을 부모로 준 답글 작성은 id만 담은 WARN 한 줄을 남긴다`() {
        val parent = saveComment(otherFeed, null)

        val events = capturingCommentLogs { assertThat(postComment(parent.id)).isEqualTo(200) }

        assertThat(events.map { it.loggerName to it.level })
            .containsExactly(CreateFeedCommentUseCaseImpl::class.java.name to Level.WARN)
        assertThat(events.single().formattedMessage).isEqualTo(
            "다른 피드의 댓글을 부모로 한 답글을 부모 댓글의 피드에 저장합니다: feedId=${pathFeed.id}, " +
                "parentCommentId=${parent.id}, parentFeedId=${otherFeed.id}, memberId=${author.id}"
        )
        assertThat(events.single().throwableProxy).isNull()
        assertThat(feedCommentJpaRepository.findAll().map { it.feed.id }).containsOnly(otherFeed.id)
    }

    @Test
    @DisplayName("다른 피드 댓글을 부모로 줘도 내용이 1000자를 넘으면 400 FD105이고 저장도 WARN도 없다")
    fun `교차 부모라도 FD105면 로그를 남기지 않는다`() {
        val parent = saveComment(otherFeed, null)

        val events = capturingCommentLogs {
            ErrorResponseBytes.assertExact(commentResponse(parent.id, TOO_LONG_CONTENT), FEED_COMMENT_CONTENT_TOO_LONG)
        }

        assertThat(events).isEmpty()
        assertThat(feedCommentJpaRepository.findAll().map { it.id }).containsExactly(parent.id)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(QuietParent::class)
    @DisplayName("부모 없음·같은 피드 댓글·없는 댓글 id로 작성하면 200이고 유스케이스·어댑터 로그를 남기지 않는다")
    fun `다른 피드 부모가 아닌 작성은 로그를 남기지 않는다`(quietParent: QuietParent) {
        val parentId = when (quietParent) {
            QuietParent.NONE -> null
            QuietParent.SAME_FEED -> saveComment(pathFeed, null).id
            QuietParent.MISSING -> MISSING_COMMENT_ID
        }

        val events = capturingCommentLogs { assertThat(postComment(parentId)).isEqualTo(200) }

        assertThat(events).isEmpty()
    }

    @Test
    @DisplayName("이미 저장된, 다른 피드 댓글을 부모로 둔 답글을 작성자가 수정하면 200이고 유스케이스·어댑터 로그를 남기지 않는다")
    fun `다른 피드 부모 답글 수정은 로그를 남기지 않는다`() {
        val reply = saveComment(pathFeed, saveComment(otherFeed, null))

        val events = capturingCommentLogs { assertThat(putComment(reply.id!!)).isEqualTo(200) }

        assertThat(events).isEmpty()
    }

    private fun capturingCommentLogs(action: () -> Unit): List<ILoggingEvent> =
        LogCapture(CreateFeedCommentUseCaseImpl::class.java).use { useCase ->
            LogCapture(FeedCommentRepositoryAdapter::class.java).use { adapter ->
                action()
                listOf(useCase, adapter).flatMap { logs -> LEVELS.flatMap { logs.events(it) } }
            }
        }

    private fun saveFeed(board: BoardJpaEntity, title: String): FeedJpaEntity =
        feedJpaRepository.save(FeedJpaEntity(title = title, content = "내용", member = author, board = board))

    private fun saveComment(feed: FeedJpaEntity, parent: FeedCommentJpaEntity?): FeedCommentJpaEntity =
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "기존 댓글", feed = feed, member = author, parentComment = parent)
        )

    private fun postComment(parentId: Long?): Int = commentResponse(parentId, "새 댓글").statusCode

    private fun commentResponse(parentId: Long?, content: String): Response =
        RestAssured.given()
            .headers(createAuthHeaders(author.id))
            .contentType(ContentType.JSON)
            .body(mapOf("content" to content, "parentCommentId" to parentId))
            .`when`()
            .post("/api/v1/feeds/{feedId}/comments", pathFeed.id)

    private fun putComment(commentId: Long): Int =
        RestAssured.given()
            .headers(createAuthHeaders(author.id))
            .contentType(ContentType.JSON)
            .body(mapOf("content" to "수정한 댓글"))
            .`when`()
            .put("/api/v1/feeds/comments/{commentId}", commentId)
            .statusCode

    enum class QuietParent { NONE, SAME_FEED, MISSING }

    companion object {
        private const val MISSING_COMMENT_ID = 999_999L
        private val LEVELS = listOf(Level.ERROR, Level.WARN, Level.INFO)
        private val TOO_LONG_CONTENT = "가".repeat(1001)
    }
}
