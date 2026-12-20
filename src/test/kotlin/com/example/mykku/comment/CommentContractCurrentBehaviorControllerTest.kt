package com.example.mykku.comment

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.common.time.DomainClock
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.exception.MemberErrorCode
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * P34 ①: 댓글 모듈 통합(MAINT-01·26·28·38) 전에 대상별로 갈라진 규칙을 고정한다.
 * - 여러 오류가 겹치면 피드는 MB201 → FD001 → FD105, 덕담은 MB201 → DM001 → DM002 → DM103 → DM102 순서다.
 *   (덕담의 MB001은 @CurrentMember가 회원을 이미 찾은 뒤라 HTTP로는 닿지 않는다. 유스케이스 단위 테스트가 본다.)
 * - 피드는 부모를 검증하지 않으므로, 없는 부모·답글 부모로도 길이 검사(FD105)까지 간다.
 * - 같은 내용으로 수정하면 피드는 updated_at이 바뀌고 덕담은 그대로다.
 * - 수정 PUT 응답 updatedAt은 도메인 값이고, 직후 GET은 DB에 남은 감사 값을 보여 준다.
 * 이미 고정된 것(단일 오류 코드, 부모 처리, 403·404, 감사 시각 창)은 각 컨트롤러 테스트와
 * CommentResponseSamplePointControllerTest에 있다.
 */
@DisplayName("댓글 규약 현재 동작 - 다중 오류 우선순위, 같은 내용 수정의 updated_at 차이, 수정 응답과 직후 GET (P34 ①)")
class CommentContractCurrentBehaviorControllerTest : BaseControllerTest() {

    @Autowired private lateinit var feedJpaRepository: FeedJpaRepository
    @Autowired private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository
    @Autowired private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository
    @Autowired private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository
    @Autowired private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var author: MemberJpaEntity
    private lateinit var incomplete: MemberJpaEntity
    private lateinit var feed: FeedJpaEntity
    private lateinit var feedComment: FeedCommentJpaEntity
    private lateinit var feedReply: FeedCommentJpaEntity
    private lateinit var dailyMessage: DailyMessageJpaEntity
    private lateinit var dmComment: DailyMessageCommentJpaEntity
    private lateinit var dmReply: DailyMessageCommentJpaEntity

    @BeforeEach
    fun setUpFixture() {
        author = createAndSaveMember(memberId = "contractauthor", email = "ca@example.com", socialId = "ca")
        incomplete = createAndSaveMember(memberId = null, email = "ci@example.com", socialId = "ci")
        feed = feedJpaRepository.save(
            FeedJpaEntity(title = "규약 피드", content = "본문", member = author, board = createAndSaveBoard())
        )
        feedComment = feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "댓글", feed = feed, member = author))
        feedReply = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "답글", feed = feed, parentComment = feedComment, member = author)
        )
        dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "규약 덕담", content = "내용", date = LocalDate.now())
        )
        dmComment = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(content = "댓글", dailyMessage = dailyMessage, member = author)
        )
        dmReply = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(
                content = "답글", dailyMessage = dailyMessage, parentComment = dmComment, member = author
            )
        )
    }

    @Test
    @DisplayName("피드 댓글 작성: 프로필 미완성·없는 피드·1001자가 겹치면 403 MB201이고, 프로필이 있으면 404 FD001이다")
    fun `피드 MB201 다음 FD001`() {
        val incompleteResponse = postFeedComment(incomplete, MISSING_ID, MISSING_ID, TOO_LONG)
        assertError(incompleteResponse, MemberErrorCode.PROFILE_NOT_COMPLETED)
        assertError(postFeedComment(author, MISSING_ID, MISSING_ID, TOO_LONG), FeedErrorCode.FEED_NOT_FOUND)
        assertCommentCounts()
    }

    @Test
    @DisplayName("피드 댓글 작성: 부모를 검증하지 않으므로 없는 부모·답글 부모·부모 없음 모두 1001자면 400 FD105다")
    fun `피드 부모 상관없이 FD105`() {
        listOf(MISSING_ID, feedReply.id!!, null).forEach { parentId ->
            val response = postFeedComment(author, feed.id!!, parentId, TOO_LONG)
            assertError(response, FeedErrorCode.FEED_COMMENT_CONTENT_TOO_LONG)
        }
        assertCommentCounts()
    }

    @Test
    @DisplayName("덕담 댓글 작성: 프로필 미완성·없는 덕담·없는 부모·1001자가 겹치면 403 MB201이다")
    fun `덕담 MB201 먼저`() {
        assertError(
            postDailyMessageComment(incomplete, MISSING_ID, MISSING_ID, TOO_LONG),
            MemberErrorCode.PROFILE_NOT_COMPLETED
        )
        assertCommentCounts()
    }

    @Test
    @DisplayName("덕담 댓글 작성: 없는 덕담이면 답글 부모·1001자여도 404 DM001이다")
    fun `덕담 DM001 다음`() {
        assertError(
            postDailyMessageComment(author, MISSING_ID, dmReply.id!!, TOO_LONG),
            DailyMessageErrorCode.DAILY_MESSAGE_NOT_FOUND
        )
        assertCommentCounts()
    }

    @Test
    @DisplayName("덕담 댓글 작성: 없는 부모 + 1001자는 404 DM002, 답글 부모 + 1001자는 400 DM103, 답글 부모 + 정상 길이도 400 DM103이다")
    fun `덕담 DM002 DM103 DM102 순서`() {
        val id = dailyMessage.id!!
        val replyId = dmReply.id!!
        assertError(
            postDailyMessageComment(author, id, MISSING_ID, TOO_LONG),
            DailyMessageErrorCode.DAILY_MESSAGE_COMMENT_NOT_FOUND
        )
        assertError(postDailyMessageComment(author, id, replyId, TOO_LONG), DailyMessageErrorCode.REPLY_DEPTH_EXCEEDED)
        assertError(postDailyMessageComment(author, id, replyId, "답글의 답글"), DailyMessageErrorCode.REPLY_DEPTH_EXCEEDED)
        assertError(
            postDailyMessageComment(author, id, dmComment.id!!, TOO_LONG),
            DailyMessageErrorCode.DAILY_MESSAGE_COMMENT_CONTENT_TOO_LONG
        )
        assertCommentCounts()
    }

    @Test
    @DisplayName("같은 내용으로 수정하면 피드 댓글은 200·응답 updatedAt은 도메인 값(T1)이고, DB updated_at은 감사 시각으로 바뀐다")
    fun `피드 같은 내용 수정은 updated_at 갱신`() {
        seedUpdatedAt("feed_comment", feedComment.id!!)
        val before = LocalDateTime.now()

        val response = DomainClock.withClock(T1_CLOCK) {
            put("/api/v1/feeds/comments/{id}", feedComment.id!!, feedComment.content)
        }

        val after = LocalDateTime.now()
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<String>("data.updatedAt")).isEqualTo(T1_JSON)
        assertThat(storedUpdatedAt("feed_comment", feedComment.id!!))
            .isBetween(before.minusNanos(1_000), after.plusNanos(1_000))
        assertThat(storedContent("feed_comment", feedComment.id!!)).isEqualTo(feedComment.content)
    }

    @Test
    @DisplayName("같은 내용으로 수정하면 덕담 댓글은 200·응답 updatedAt은 도메인 값(T1)이지만, UPDATE가 나가지 않아 DB updated_at은 그대로다")
    fun `덕담 같은 내용 수정은 updated_at 유지`() {
        seedUpdatedAt("daily_message_comment", dmComment.id!!)

        val response = DomainClock.withClock(T1_CLOCK) {
            put("/api/v1/daily-messages/comments/{id}", dmComment.id!!, dmComment.content)
        }

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<String>("data.updatedAt")).isEqualTo(T1_JSON)
        assertThat(storedUpdatedAt("daily_message_comment", dmComment.id!!)).isEqualTo(SEEDED)
        assertThat(storedContent("daily_message_comment", dmComment.id!!)).isEqualTo(dmComment.content)
    }

    @Test
    @DisplayName("수정 PUT 응답 updatedAt은 도메인 값(T1)이고, 직후 목록 GET의 updatedAt은 DB에 남은 감사 값이라 서로 다르다")
    fun `수정 응답과 직후 GET`() {
        val targets = listOf(
            CommentTarget(
                "/api/v1/feeds/comments/{id}",
                "feed_comment",
                feedComment.id!!,
                "/api/v1/feeds/{id}/comments",
                feed.id!!
            ),
            CommentTarget(
                "/api/v1/daily-messages/comments/{id}",
                "daily_message_comment",
                dmComment.id!!,
                "/api/v1/daily-messages/{id}/comments",
                dailyMessage.id!!
            )
        )
        targets.forEach { (putPath, table, commentId, listPath, targetId) ->
            val response = DomainClock.withClock(T1_CLOCK) { put(putPath, commentId, "수정 내용") }
            assertThat(response.statusCode).isEqualTo(200)
            assertThat(response.path<String>("data.updatedAt")).isEqualTo(T1_JSON)

            val listed = RestAssured.given().headers(createAuthHeaders(author.id))
                .`when`().get(listPath, targetId)
                .then().statusCode(200)
                .extract().path<String>("data.comments.find { it.id == $commentId }.updatedAt")
            assertThat(listed).isNotEqualTo(T1_JSON)
            // 생성 시각이 아니라 PUT 뒤 DB에 남은 updated_at 그대로다.
            assertThat(LocalDateTime.parse(listed)).isEqualTo(storedUpdatedAt(table, commentId))
            assertThat(LocalDateTime.parse(listed)).isNotEqualTo(storedCreatedAt(table, commentId))
        }
    }

    private fun assertError(response: Response, error: DomainErrorCode) {
        response.then()
            .statusCode(error.status.value())
            .body("code", equalTo(error.code))
            .body("message", equalTo(error.message))
    }

    private fun assertCommentCounts() {
        assertThat(feedCommentJpaRepository.count()).isEqualTo(2L)
        assertThat(dailyMessageCommentJpaRepository.count()).isEqualTo(2L)
    }

    private fun seedUpdatedAt(table: String, id: Long) {
        jdbcTemplate.update("UPDATE $table SET updated_at = ? WHERE id = ?", SEEDED, id)
        assertThat(storedUpdatedAt(table, id)).isEqualTo(SEEDED)
    }

    private fun storedUpdatedAt(table: String, id: Long): LocalDateTime =
        jdbcTemplate.queryForObject("SELECT updated_at FROM $table WHERE id = ?", LocalDateTime::class.java, id)!!

    private fun storedCreatedAt(table: String, id: Long): LocalDateTime =
        jdbcTemplate.queryForObject("SELECT created_at FROM $table WHERE id = ?", LocalDateTime::class.java, id)!!

    private data class CommentTarget(
        val putPath: String,
        val table: String,
        val commentId: Long,
        val listPath: String,
        val targetId: Long
    )

    private fun storedContent(table: String, id: Long): String =
        jdbcTemplate.queryForObject("SELECT content FROM $table WHERE id = ?", String::class.java, id)!!

    private fun postFeedComment(member: MemberJpaEntity, feedId: Long, parentId: Long?, content: String): Response =
        post("/api/v1/feeds/{id}/comments", member, feedId, parentId, content)

    private fun postDailyMessageComment(
        member: MemberJpaEntity,
        dailyMessageId: Long,
        parentId: Long?,
        content: String
    ): Response = post("/api/v1/daily-messages/{id}/comments", member, dailyMessageId, parentId, content)

    private fun post(
        path: String,
        member: MemberJpaEntity,
        targetId: Long,
        parentId: Long?,
        content: String
    ): Response =
        RestAssured.given().headers(createAuthHeaders(member.id))
            .contentType(ContentType.JSON)
            .body(mapOf("content" to content, "parentCommentId" to parentId))
            .`when`().post(path, targetId)

    private fun put(path: String, commentId: Long, content: String): Response =
        RestAssured.given().headers(createAuthHeaders(author.id))
            .contentType(ContentType.JSON)
            .body(mapOf("content" to content))
            .`when`().put(path, commentId)

    private companion object {
        const val MISSING_ID = 999_999L
        val TOO_LONG = "가".repeat(1001)
        val SEEDED: LocalDateTime = LocalDateTime.of(2019, 6, 1, 0, 0)
        val T1: LocalDateTime = LocalDateTime.of(2020, 1, 1, 12, 34, 56, 123_456_789)
        const val T1_JSON = "2020-01-01T12:34:56.123456789"
        val T1_CLOCK: Clock = Clock.fixed(T1.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault())
    }
}
