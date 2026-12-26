package com.example.mykku.like.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.exception.BoardErrorCode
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
import com.example.mykku.util.HibernateStatisticsDelta
import io.restassured.RestAssured
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.env.Environment
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate

@DisplayName("좋아요 등록의 대상 확인 - 응답 코드, 행, SQL 수 현재 동작 (MAINT-83 기준)")
class LikeRegisterStatementControllerTest : BaseControllerTest() {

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

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var environment: Environment

    private val liker: MemberJpaEntity by lazy { createMember("stmtliker") }

    private val author: MemberJpaEntity by lazy { createMember("stmtauthor") }

    // 좋아요 어댑터가 저장 전에 회원을 다시 읽는다. OSIV가 켜져 있으면 @CurrentMember가 읽은 엔티티라 SQL이 없고,
    // OSIV를 끄면(osivOffTest·환경 변수 모두 Spring 설정으로 읽는다) SELECT 한 번이 더 나간다
    private val adapterMemberLookup: Long by lazy {
        if (environment.getProperty("spring.jpa.open-in-view", Boolean::class.java, true)) 0L else 1L
    }

    @Test
    @DisplayName("게시판 즐겨찾기 - 있는 게시판은 200이고 SQL 수가 그대로다")
    fun `likeBoard - 있는 게시판`() {
        val boardId = createAndSaveBoard().id!!

        assertRegistered(BOARD_PATH, boardId, "like_board", expectedStatements = BOARD_OK)
    }

    @Test
    @DisplayName("게시판 즐겨찾기 - 없는 게시판은 404 BO001이고 행이 없으며 SQL 수가 그대로다")
    fun `likeBoard - 없는 게시판`() {
        assertRejected(BOARD_PATH, "like_board", BoardErrorCode.BOARD_NOT_FOUND.code, BOARD_MISSING)
    }

    @Test
    @DisplayName("피드 좋아요 - 있는 피드는 200이고 SQL 수는 게시판 공개 판정 1문장만 는다")
    fun `likeFeed - 있는 피드`() {
        assertRegistered(FEED_PATH, saveFeed().id!!, "like_feed", expectedStatements = FEED_OK)
    }

    @Test
    @DisplayName("피드 좋아요 - 없는 피드는 404 FD001이고 행이 없으며 SQL 수가 그대로다")
    fun `likeFeed - 없는 피드`() {
        assertRejected(FEED_PATH, "like_feed", FeedErrorCode.FEED_NOT_FOUND.code, FEED_MISSING)
    }

    @Test
    @DisplayName("피드 댓글 좋아요 - 있는 댓글은 200이고 SQL 수는 게시판 공개 판정 1문장만 는다")
    fun `likeFeedComment - 있는 댓글`() {
        val comment = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "댓글", feed = saveFeed(), member = author)
        )

        assertRegistered(FEED_COMMENT_PATH, comment.id!!, "like_feed_comment", expectedStatements = FEED_COMMENT_OK)
    }

    @Test
    @DisplayName("피드 댓글 좋아요 - 없는 댓글은 404 FD002이고 행이 없으며 SQL 수가 그대로다")
    fun `likeFeedComment - 없는 댓글`() {
        assertRejected(
            FEED_COMMENT_PATH,
            "like_feed_comment",
            FeedErrorCode.FEED_COMMENT_NOT_FOUND.code,
            FEED_COMMENT_MISSING
        )
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 - 있는 댓글은 200이고 SQL 수가 그대로다")
    fun `likeDailyMessageComment - 있는 댓글`() {
        val dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "오늘의 덕담", content = "좋은 하루", date = LocalDate.of(2026, 1, 15))
        )
        val comment = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(content = "댓글", dailyMessage = dailyMessage, member = author)
        )

        assertRegistered(
            DAILY_MESSAGE_COMMENT_PATH,
            comment.id!!,
            "like_daily_message_comment",
            expectedStatements = DAILY_MESSAGE_COMMENT_OK
        )
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 - 없는 댓글은 404 DM002이고 행이 없으며 SQL 수가 그대로다")
    fun `likeDailyMessageComment - 없는 댓글`() {
        assertRejected(
            DAILY_MESSAGE_COMMENT_PATH,
            "like_daily_message_comment",
            DailyMessageErrorCode.DAILY_MESSAGE_COMMENT_NOT_FOUND.code,
            DAILY_MESSAGE_COMMENT_MISSING
        )
    }

    private fun assertRegistered(path: String, targetId: Long, likeTable: String, expectedStatements: Long) {
        val authorization = getBearerToken(liker.id)
        lateinit var response: ExtractableResponse<Response>

        val statements = HibernateStatisticsDelta(entityManagerFactory).statements {
            response = postLike(authorization, path, targetId)
        }

        assertThat(response.statusCode()).isEqualTo(200)
        assertThat(likeIdsOf(likeTable)).containsExactly(response.jsonPath().getLong("data.id"))
        assertThat(statements).isEqualTo(expectedStatements + adapterMemberLookup)
    }

    private fun assertRejected(path: String, likeTable: String, code: String, expectedStatements: Long) {
        val authorization = getBearerToken(liker.id)
        lateinit var response: ExtractableResponse<Response>

        val statements = HibernateStatisticsDelta(entityManagerFactory).statements {
            response = postLike(authorization, path, MISSING_ID)
        }

        assertThat(response.statusCode()).isEqualTo(404)
        assertThat(response.path<String>("code")).isEqualTo(code)
        assertThat(likeIdsOf(likeTable)).isEmpty()
        // 대상이 없으면 서비스가 어댑터를 부르기 전에 404를 던지므로 OSIV를 꺼도 회원을 다시 읽지 않는다
        assertThat(statements).isEqualTo(expectedStatements)
    }

    private fun postLike(authorization: String, path: String, id: Long): ExtractableResponse<Response> =
        RestAssured.given()
            .header("Authorization", authorization)
            .`when`()
            .post(path, id)
            .then()
            .extract()

    private fun likeIdsOf(likeTable: String): List<Long> =
        jdbcTemplate.queryForList("SELECT id FROM $likeTable WHERE member_id = ?", Long::class.java, liker.id)
            .requireNoNulls()

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private fun saveFeed(): FeedJpaEntity =
        feedJpaRepository.save(
            FeedJpaEntity(title = "피드", content = "피드 내용", board = createAndSaveBoard(), member = author)
        )

    private companion object {
        const val MISSING_ID = 999_999L
        const val BOARD_PATH = "/api/v1/likes/boards/{boardId}"
        const val FEED_PATH = "/api/v1/likes/feeds/{feedId}"
        const val FEED_COMMENT_PATH = "/api/v1/likes/feed-comments/{feedCommentId}"
        const val DAILY_MESSAGE_COMMENT_PATH = "/api/v1/likes/daily-message-comments/{dailyMessageCommentId}"

        // 회원 조회(@CurrentMember), 중복 확인, 대상 조회, INSERT. 게시판 외에는 커밋 뒤 활동 기록 SQL 6번이 더 나간다
        const val BOARD_OK = 4L
        const val VISIBILITY_LOOKUP = 1L
        const val ACTIVITY_OUTBOX = 2L
        const val FEED_OK = 8L + VISIBILITY_LOOKUP + ACTIVITY_OUTBOX
        const val FEED_COMMENT_OK = 8L + VISIBILITY_LOOKUP + ACTIVITY_OUTBOX
        const val DAILY_MESSAGE_COMMENT_OK = 8L + VISIBILITY_LOOKUP + ACTIVITY_OUTBOX

        // 회원 조회(@CurrentMember), 중복 확인, 서비스의 대상 조회까지만 나가는 SQL 수
        const val BOARD_MISSING = 3L
        const val FEED_MISSING = 3L
        const val FEED_COMMENT_MISSING = 3L
        const val DAILY_MESSAGE_COMMENT_MISSING = 3L
    }
}
