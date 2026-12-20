package com.example.mykku.like.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notification.adapter.output.event.CommunityNotificationProperties
import io.restassured.RestAssured
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Connection
import java.time.Duration
import java.time.LocalDate
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName("좋아요 등록 동시 요청 통합 테스트")
class LikeConcurrentRegistrationControllerTest : BaseControllerTest() {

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
    private lateinit var dataSource: DataSource

    @Autowired
    private lateinit var communityNotificationProperties: CommunityNotificationProperties

    private val liker: MemberJpaEntity by lazy { createMember("raceliker") }

    private val author: MemberJpaEntity by lazy { createMember("raceauthor") }

    @BeforeEach
    fun requirePerformanceSchema() {
        val performanceSchema = jdbcTemplate.queryForObject("SELECT @@performance_schema", Int::class.java)
        assertThat(performanceSchema).withFailMessage(PERFORMANCE_SCHEMA_REQUIRED, performanceSchema).isEqualTo(1)
    }

    @Test
    @DisplayName("게시판 즐겨찾기 - 같은 회원의 같은 게시판 즐겨찾기 요청 두 건의 저장이 겹친 경우")
    fun `likeBoard - 두 요청이 모두 중복 확인을 지난 뒤 저장이 겹치면 한 건은 200이고 다른 한 건은 409 C302이며 행은 하나다`() {
        val board = createAndSaveBoard()

        val responses = raceBehindRowLock("board", board.id!!, "/api/v1/likes/boards/{boardId}")

        assertOneCreatedAndOneConflict(responses, "like_board")
    }

    @Test
    @DisplayName("피드 좋아요 - 같은 회원의 같은 피드 좋아요 요청 두 건의 저장이 겹친 경우")
    fun `likeFeed - 두 요청이 모두 중복 확인을 지난 뒤 저장이 겹치면 한 건은 200이고 다른 한 건은 409 C302이며 행은 하나다`() {
        val feed = saveFeed()

        val responses = raceBehindRowLock("feed", feed.id!!, "/api/v1/likes/feeds/{feedId}")

        assertOneCreatedAndOneConflict(responses, "like_feed")
    }

    @Test
    @DisplayName("피드 좋아요 - 알림을 켠 상태에서 같은 회원의 같은 피드 좋아요 요청 두 건의 저장이 겹친 경우 (명세 D14)")
    fun `likeFeed - 알림을 켜도 겹친 두 요청은 200과 409 C302이고 좋아요 행과 작성자 알림은 하나씩이다`() {
        val feed = saveFeed()

        val responses = withCommunityNotification {
            raceBehindRowLock("feed", feed.id!!, "/api/v1/likes/feeds/{feedId}")
        }

        assertOneCreatedAndOneConflict(responses, "like_feed")
        assertThat(notificationReceiverIds()).containsExactly(author.id)
    }

    @Test
    @DisplayName("피드 댓글 좋아요 - 같은 회원의 같은 댓글 좋아요 요청 두 건의 저장이 겹친 경우")
    fun `likeFeedComment - 두 요청이 모두 중복 확인을 지난 뒤 저장이 겹치면 한 건은 200이고 다른 한 건은 409 C302이며 행은 하나다`() {
        val comment = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "경합 댓글", feed = saveFeed(), member = author)
        )

        val responses = raceBehindRowLock("feed_comment", comment.id!!, "/api/v1/likes/feed-comments/{feedCommentId}")

        assertOneCreatedAndOneConflict(responses, "like_feed_comment")
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 - 같은 회원의 같은 댓글 좋아요 요청 두 건의 저장이 겹친 경우")
    fun `likeDailyMessageComment - 두 요청이 모두 중복 확인을 지난 뒤 저장이 겹치면 한 건은 200이고 다른 한 건은 409 C302이며 행은 하나다`() {
        val comment = saveDailyMessageComment()

        val responses = raceBehindRowLock("daily_message_comment", comment.id!!, DAILY_MESSAGE_COMMENT_LIKE_PATH)

        assertOneCreatedAndOneConflict(responses, "like_daily_message_comment")
    }

    private fun raceBehindRowLock(table: String, id: Long, path: String): List<ExtractableResponse<Response>> {
        val authorization = getBearerToken(liker.id)
        fillConnectionPool(RACERS + 2)
        val executor = Executors.newFixedThreadPool(RACERS)
        try {
            dataSource.connection.use { lockHolder ->
                lockRow(lockHolder, table, id)
                val futures = List(RACERS) { executor.submit(Callable { postLike(authorization, path, id) }) }
                awaitWaitingLocks(RACERS)
                lockHolder.commit()
                return futures.map { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
            }
        } finally {
            executor.shutdownNow()
        }
    }

    private fun lockRow(connection: Connection, table: String, id: Long) {
        connection.autoCommit = false
        connection.prepareStatement("SELECT id FROM $table WHERE id = ? FOR UPDATE").use { statement ->
            statement.setLong(1, id)
            statement.executeQuery().close()
        }
    }

    private fun awaitWaitingLocks(count: Int) {
        await().atMost(Duration.ofSeconds(TIMEOUT_SECONDS)).until { waitingLockCount() >= count }
    }

    private fun waitingLockCount(): Int = jdbcTemplate.queryForObject(WAITING_LOCKS_QUERY, Int::class.java) ?: 0

    private fun postLike(authorization: String, path: String, id: Long): ExtractableResponse<Response> =
        RestAssured.given()
            .header("Authorization", authorization)
            .`when`()
            .post(path, id)
            .then()
            .extract()

    private fun assertOneCreatedAndOneConflict(responses: List<ExtractableResponse<Response>>, likeTable: String) {
        assertThat(responses.map { it.statusCode() }).containsExactlyInAnyOrder(200, 409)
        val conflict = responses.single { it.statusCode() == 409 }
        assertThat(conflict.path<String>("code")).isEqualTo(CommonErrorCode.DATA_INTEGRITY_VIOLATION.code)
        val createdId = responses.single { it.statusCode() == 200 }.jsonPath().getLong("data.id")
        assertThat(likeIdsOf(likeTable)).containsExactly(createdId)
    }

    private fun <T> withCommunityNotification(block: () -> T): T {
        val original = communityNotificationProperties.enabled
        communityNotificationProperties.enabled = true
        try {
            return block()
        } finally {
            communityNotificationProperties.enabled = original
        }
    }

    private fun notificationReceiverIds(): List<Long> =
        jdbcTemplate.queryForList("SELECT receiver_id FROM notification", Long::class.java).requireNoNulls()

    private fun likeIdsOf(likeTable: String): List<Long> =
        jdbcTemplate.queryForList("SELECT id FROM $likeTable WHERE member_id = ?", Long::class.java, liker.id)
            .requireNoNulls()

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private fun saveFeed(): FeedJpaEntity =
        feedJpaRepository.save(
            FeedJpaEntity(title = "경합 피드", content = "경합 피드 내용", board = createAndSaveBoard(), member = author)
        )

    private fun saveDailyMessageComment(): DailyMessageCommentJpaEntity {
        val dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "오늘의 덕담", content = "좋은 하루", date = LocalDate.of(2026, 1, 15))
        )
        return dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(content = "경합 댓글", dailyMessage = dailyMessage, member = author)
        )
    }

    private companion object {
        const val RACERS = 2
        const val TIMEOUT_SECONDS = 30L
        const val DAILY_MESSAGE_COMMENT_LIKE_PATH = "/api/v1/likes/daily-message-comments/{dailyMessageCommentId}"
        const val WAITING_LOCKS_QUERY = "SELECT COUNT(*) FROM performance_schema.data_locks " +
            "WHERE OBJECT_SCHEMA = DATABASE() AND LOCK_STATUS = 'WAITING'"
        const val PERFORMANCE_SCHEMA_REQUIRED = "MySQL performance_schema가 꺼져 있다(@@performance_schema = %s). " +
            "이 테스트는 performance_schema.data_locks에서 행 잠금 대기 수를 읽으므로 performance_schema를 켠 MySQL에서 돌려야 한다"
    }
}
