package com.example.mykku.common.time

import com.example.mykku.BaseControllerTest
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 응답 시각의 표본 지점 (P33, D22).
 * - 댓글 수정 PUT 2종: 저장 전에 도메인이 찍은 값(T1)을 응답한다.
 * - 댓글 생성: 저장 직후 감사 값(createdAt == updatedAt)을 응답한다.
 * 도메인 시계(DomainClock)만 과거 시각 T1로 고정하고, 감사는 Clock 빈(실제 시계)을 쓰게 둬서 두 출처를 구별한다.
 */
@DisplayName("응답 시각 표본 지점 - 댓글 수정 PUT은 도메인 시각, 댓글 생성은 저장 직후 감사 시각을 응답한다")
class CommentResponseSamplePointControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate
    private lateinit var author: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        author = createAndSaveMember(memberId = "samplepoint", email = "samplepoint@example.com")
    }

    @Test
    @DisplayName("피드 댓글 수정 PUT 응답 updatedAt은 도메인 시계 값 T1 그대로이고, 저장된 updated_at은 PUT 동안의 감사 시각으로 바뀐다")
    fun `피드 댓글 수정 응답은 도메인 시각`() {
        val comment = saveFeedComment()
        seedUpdatedAt("feed_comment", comment.id!!)
        val before = LocalDateTime.now()

        val response = DomainClock.withClock(T1_CLOCK) { putFeedComment(comment.id!!) }

        val after = LocalDateTime.now()
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<String>("data.updatedAt")).isEqualTo(T1_JSON)
        assertWithinAuditWindow(storedUpdatedAt("feed_comment", comment.id!!), before, after)
    }

    @Test
    @DisplayName("덕담 댓글 수정 PUT 응답 updatedAt은 도메인 시계 값 T1 그대로이고, 저장된 updated_at은 PUT 동안의 감사 시각으로 바뀐다")
    fun `덕담 댓글 수정 응답은 도메인 시각`() {
        val comment = saveDailyMessageComment()
        seedUpdatedAt("daily_message_comment", comment.id!!)
        val before = LocalDateTime.now()

        val response = DomainClock.withClock(T1_CLOCK) { putDailyMessageComment(comment.id!!) }

        val after = LocalDateTime.now()
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<String>("data.updatedAt")).isEqualTo(T1_JSON)
        assertWithinAuditWindow(storedUpdatedAt("daily_message_comment", comment.id!!), before, after)
    }

    @Test
    @DisplayName("피드·덕담 댓글 생성 응답은 도메인 시계가 아니라 삽입 때의 감사 값(저장된 created_at과 1µs 안, 소수 7자리 이상)이고 createdAt == updatedAt이다")
    fun `댓글 생성 응답은 감사 시각`() {
        val feed = saveFeed()
        val dailyMessage = saveDailyMessage()
        val before = LocalDateTime.now()

        val responses = DomainClock.withClock(T1_CLOCK) {
            listOf(
                "feed_comment" to postFeedComment(feed),
                "daily_message_comment" to postDailyMessageComment(dailyMessage)
            )
        }

        val after = LocalDateTime.now()
        responses.forEach { (table, response) ->
            assertThat(response.statusCode).isEqualTo(200)
            val raw = response.path<String>("data.createdAt")
            val createdAt = LocalDateTime.parse(raw)
            assertThat(response.path<String>("data.updatedAt")).isEqualTo(raw)
            assertThat(raw.substringAfter('.').length).isGreaterThanOrEqualTo(7)
            assertThat(createdAt).isBetween(before, after)
            val stored = jdbcTemplate.queryForObject(
                "SELECT created_at FROM $table WHERE id = ?", LocalDateTime::class.java, response.path<Int>("data.id")
            )!!
            assertThat(Duration.between(createdAt, stored).abs()).isLessThan(Duration.ofNanos(1_000))
        }
    }

    private fun seedUpdatedAt(table: String, id: Long) {
        jdbcTemplate.update("UPDATE $table SET updated_at = ? WHERE id = ?", SEEDED, id)
        assertThat(storedUpdatedAt(table, id)).isEqualTo(SEEDED)
    }

    private fun storedUpdatedAt(table: String, id: Long): LocalDateTime =
        jdbcTemplate.queryForObject("SELECT updated_at FROM $table WHERE id = ?", LocalDateTime::class.java, id)!!

    // DATETIME(6)는 µs로 반올림·절삭되므로 창 양끝을 1µs씩 넓힌다.
    private fun assertWithinAuditWindow(stored: LocalDateTime, before: LocalDateTime, after: LocalDateTime) {
        assertThat(stored).isBetween(before.minusNanos(1_000), after.plusNanos(1_000))
    }

    private fun saveFeed(): FeedJpaEntity =
        feedJpaRepository.save(
            FeedJpaEntity(title = "피드", content = "내용", member = author, board = createAndSaveBoard())
        )

    private fun saveFeedComment(): FeedCommentJpaEntity =
        feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "기존 댓글", feed = saveFeed(), member = author))

    private fun saveDailyMessage(): DailyMessageJpaEntity =
        dailyMessageJpaRepository.save(DailyMessageJpaEntity(title = "덕담", content = "내용", date = LocalDate.now()))

    private fun saveDailyMessageComment(): DailyMessageCommentJpaEntity =
        dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(content = "기존 댓글", dailyMessage = saveDailyMessage(), member = author)
        )

    private fun putFeedComment(commentId: Long): Response =
        request(mapOf("content" to "수정한 댓글")).put("/api/v1/feeds/comments/{commentId}", commentId)

    private fun putDailyMessageComment(commentId: Long): Response =
        request(mapOf("content" to "수정한 댓글")).put("/api/v1/daily-messages/comments/{commentId}", commentId)

    private fun postFeedComment(feed: FeedJpaEntity): Response =
        request(mapOf("content" to "새 댓글")).post("/api/v1/feeds/{feedId}/comments", feed.id)

    private fun postDailyMessageComment(dailyMessage: DailyMessageJpaEntity): Response =
        request(mapOf("content" to "새 댓글")).post("/api/v1/daily-messages/{dailyMessageId}/comments", dailyMessage.id)

    private fun request(body: Map<String, String>) =
        RestAssured.given()
            .headers(createAuthHeaders(author.id))
            .contentType(ContentType.JSON)
            .body(body)
            .`when`()

    companion object {
        private val T1: LocalDateTime = LocalDateTime.of(2020, 1, 1, 12, 34, 56, 123_456_789)
        private val SEEDED: LocalDateTime = LocalDateTime.of(2019, 6, 1, 0, 0)
        private const val T1_JSON = "2020-01-01T12:34:56.123456789"
        private val T1_CLOCK: Clock = Clock.fixed(T1.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault())
    }
}
