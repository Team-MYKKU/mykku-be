package com.example.mykku.like.adapter.input.web

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.Method
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate

@DisplayName("좋아요 4종의 활동 집계·취소 SQL 현재 동작 통합 테스트 (P35-② MAINT-44·45 기준)")
class LikeActivityCountControllerTest : BaseControllerTest() {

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

    private lateinit var liker: MemberJpaEntity
    private lateinit var author: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        liker = createAndSaveMember(memberId = "countliker", email = "countliker@example.com", socialId = "countliker")
        author = createAndSaveMember(memberId = "countauthor", email = "author@example.com", socialId = "author")
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(Target::class)
    @DisplayName("등록이 커밋되면 LIKE_PRESS 집계가 게시판은 그대로, 나머지는 한 번만 오르고 중복 등록·취소는 집계를 바꾸지 않는다")
    fun `등록은 집계를 한 번 올리고 중복 등록과 취소는 바꾸지 않는다`(target: Target) {
        val id = create(target)

        send(Method.POST, target, id).statusCode(200)
        assertThat(likePressCount()).isEqualTo(target.counted)

        send(Method.POST, target, id).statusCode(400)
        send(Method.DELETE, target, id).statusCode(200)
        assertThat(likePressCount()).isEqualTo(target.counted)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(Target::class)
    @DisplayName("취소 SQL은 회원 조회 → 존재 확인(id만) → 파생 삭제의 행 조회(전체 열) → 행 삭제 순서다")
    fun `취소 SQL 순서`(target: Target) {
        val id = create(target)
        send(Method.POST, target, id).statusCode(200)

        val sql = captureSql { send(Method.DELETE, target, id).statusCode(200) }

        assertThat(sql).containsExactly(
            "select member", "select ${target.table} id-only", "select ${target.table} row", "delete ${target.table}"
        )
    }

    private fun send(method: Method, target: Target, id: Long) =
        RestAssured.given().headers(createAuthHeaders(liker.id)).`when`().request(method, target.path, id).then()

    private fun likePressCount(): Long =
        jdbcTemplate.queryForList(
            "SELECT `count` FROM member_activity_count WHERE member_id = ? AND activity_type = ?",
            Long::class.java,
            liker.id,
            ActivityType.LIKE_PRESS.name
        ).singleOrNull() ?: 0L

    private fun saveFeed(): FeedJpaEntity =
        feedJpaRepository.save(
            FeedJpaEntity(title = "피드", content = "내용", board = createAndSaveBoard(), member = author)
        )

    private fun saveFeedComment(): Long =
        requirePersistedId(
            feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "댓글", feed = saveFeed(), member = author)).id,
            "FeedCommentJpaEntity"
        )

    private fun saveDailyMessageComment(): Long {
        val message = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "덕담", content = "좋은 하루", date = LocalDate.of(2026, 1, 15))
        )
        val comment = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(content = "댓글", dailyMessage = message, member = author)
        )
        return requirePersistedId(comment.id, "DailyMessageCommentJpaEntity")
    }

    private fun captureSql(action: () -> Unit): List<String> {
        val logger = LoggerFactory.getLogger("org.hibernate.SQL") as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        val (level, additive) = logger.level to logger.isAdditive
        logger.addAppender(appender)
        logger.isAdditive = false
        logger.level = Level.DEBUG
        try {
            action()
            return synchronized(appender) { appender.list.map { shape(it.formattedMessage) } }
        } finally {
            logger.level = level
            logger.isAdditive = additive
            logger.detachAppender(appender)
        }
    }

    private fun shape(sql: String): String {
        val lower = sql.trim().lowercase().replace(WS, " ")
        val table = TABLE.find(lower.substringAfter(TABLE_KEYWORD.find(lower)?.value ?: ""))?.value
        val verb = lower.substringBefore(' ')
        return if (verb == "select" && table != "member") "$verb $table ${projection(lower)}" else "$verb $table"
    }

    private fun projection(lower: String): String {
        val columns = lower.substringAfter("select ").substringBefore(" from ").split(",")
        return if (columns.size == 1 && columns.single().trim().endsWith(".id")) "id-only" else "row"
    }

    private fun create(target: Target): Long = when (target) {
        Target.BOARD -> requirePersistedId(createAndSaveBoard().id, "BoardJpaEntity")
        Target.FEED -> requirePersistedId(saveFeed().id, "FeedJpaEntity")
        Target.FEED_COMMENT -> saveFeedComment()
        Target.DAILY_MESSAGE_COMMENT -> saveDailyMessageComment()
    }

    enum class Target(val path: String, val table: String, val counted: Long) {
        BOARD("/api/v1/likes/boards/{id}", "like_board", 0L),
        FEED("/api/v1/likes/feeds/{id}", "like_feed", 1L),
        FEED_COMMENT("/api/v1/likes/feed-comments/{id}", "like_feed_comment", 1L),
        DAILY_MESSAGE_COMMENT("/api/v1/likes/daily-message-comments/{id}", "like_daily_message_comment", 1L)
    }

    private companion object {
        val WS = Regex("\\s+")
        val TABLE_KEYWORD = Regex("\\b(from|into|update)\\s")
        val TABLE = Regex("[a-z_]+")
    }
}
