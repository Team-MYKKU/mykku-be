package com.example.mykku.feed.adapter.input.web

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestTagJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestWinnerJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestTagJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestWinnerJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.Jackson2Mappers
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationEvent
import org.springframework.context.ApplicationListener
import org.springframework.context.PayloadApplicationEvent
import org.springframework.context.event.ApplicationEventMulticaster
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("피드 작성·조회·수정·삭제와 내 수상 피드의 콘테스트 경계 현재 동작 (P36-② ARCH-08·19 기준)")
class ContestFeedBoundaryCurrentBehaviorTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestTagJpaRepository: ContestTagJpaRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var contestWinnerJpaRepository: ContestWinnerJpaRepository

    @Autowired
    private lateinit var applicationEventMulticaster: ApplicationEventMulticaster

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName(
        "피드 작성은 피드·태그 저장 뒤 진행 중 콘테스트·태그를 읽고 맞는 콘테스트마다 참여 존재 확인 → 저장을 하고, " +
            "커밋 뒤 활동마다 아웃박스 미처리 행 조회·PK 삭제 뒤 집계한다"
    )
    fun `피드 작성 SQL`() {
        val member = createAndSaveMember()
        val boardId = boardIdOf()
        saveContest(listOf("태그A"))
        saveContest(listOf("태그Z"))

        val sql = captureSql { postFeed(member, boardId, listOf("태그A", "기타")).statusCode(200) }

        assertThat(sql).containsExactly(*CREATE_SQL)
        assertThat(countRows("contest_participation")).isEqualTo(1)
    }

    @Test
    @DisplayName("참여 기록 뒤 CONTEST_PARTICIPATE 발행이 실패하면 피드·태그·참여가 함께 롤백되고 발행 순서는 FEED_UPLOAD → CONTEST_PARTICIPATE다")
    fun `참여 기록 롤백`() {
        val member = createAndSaveMember()
        val boardId = boardIdOf()
        saveContest(listOf("태그A"))
        val published = mutableListOf<ActivityType>()
        val listener = failingOn(ActivityType.CONTEST_PARTICIPATE, published)

        applicationEventMulticaster.addApplicationListener(listener)
        try {
            postFeed(member, boardId, listOf("태그A")).statusCode(500).body("code", equalTo("C402"))
        } finally {
            applicationEventMulticaster.removeApplicationListener(listener)
        }

        assertThat(published).containsExactly(ActivityType.FEED_UPLOAD, ActivityType.CONTEST_PARTICIPATE)
        assertThat(listOf("feed", "feed_tag", "contest_participation").map(::countRows)).containsOnly(0)
    }

    @Test
    @DisplayName("피드 상세와 수정은 피드 태그 제목으로 콘테스트 태그를 한 번 읽어 isContestTag를 정한다")
    fun `피드 상세·수정 SQL`() {
        val member = createAndSaveMember()
        saveContest(listOf("태그A"))
        val feedId = createFeed(member, listOf("태그A", "기타"))

        val detail = captureSql {
            get(member, "/api/v1/feeds/$feedId").statusCode(200)
                .body("data.tags.isContest", equalTo(listOf(true, false)))
        }
        val update = captureSql {
            patchTags(member, feedId, listOf("기타", "태그A")).statusCode(200)
                .body("data.tags.isContest", equalTo(listOf(false, true)))
        }

        assertThat(detail).containsExactly(*DETAIL_SQL)
        assertThat(update).containsExactly(*UPDATE_SQL)
    }

    @Test
    @DisplayName("피드 삭제는 참여를 읽고 그 참여의 수상 → 참여 순서로 지운다")
    fun `피드 삭제 SQL`() {
        val member = createAndSaveMember()
        val contest = saveContest(listOf("태그A"))
        val feedId = createFeed(member, listOf("태그A"))
        saveWinner(contest)

        val sql = captureSql { delete(member, "/api/v1/feeds/$feedId").statusCode(200) }

        assertThat(sql).containsExactly(*DELETE_SQL)
        assertThat(listOf("feed", "contest_participation", "contest_winner").map(::countRows)).containsOnly(0)
    }

    @Test
    @DisplayName("내 수상 피드는 수상 → 참여 → 피드 → 숨김 게시판 id를 읽고 조립한다. 수상이 없으면 수상 조회 뒤 hasPrevious=false로 끝난다")
    fun `내 수상 피드 SQL과 빈 결과 두 갈래`() {
        val member = createAndSaveMember()
        val contest = saveContest(listOf("태그A"))
        createFeed(member, listOf("태그A"))
        val stranger = createAndSaveMember(memberId = "stranger", email = "s@example.com", socialId = "stranger")

        val sql = captureSql { get(member, MY_AWARD_FEEDS).statusCode(200).body("data.feeds", empty<Any>()) }
        saveWinner(contest)
        val awarded = captureSql { get(member, MY_AWARD_FEEDS).statusCode(200).body("data.totalElements", equalTo(1)) }
        val beyond = captureSql { get(member, "$MY_AWARD_FEEDS?page=3").statusCode(200) }

        assertThat(sql).containsExactly(*NO_AWARD_SQL)
        assertThat(awarded).containsExactly(*AWARD_SQL)
        assertThat(beyond).containsExactly(*AWARD_BEYOND_SQL)
        assertEmptyPage(get(stranger, "$MY_AWARD_FEEDS?page=3"), hasPrevious = false, totalPages = 0)
        assertEmptyPage(get(member, "$MY_AWARD_FEEDS?page=3"), hasPrevious = true, totalPages = 1)
    }

    private fun assertEmptyPage(response: ValidatableResponse, hasPrevious: Boolean, totalPages: Int) {
        response.statusCode(200)
            .body("data.feeds", empty<Any>())
            .body("data.currentPage", equalTo(3))
            .body("data.totalPages", equalTo(totalPages))
            .body("data.hasNext", equalTo(false))
            .body("data.hasPrevious", equalTo(hasPrevious))
    }

    private fun failingOn(type: ActivityType, published: MutableList<ActivityType>) =
        ApplicationListener<ApplicationEvent> { event ->
            val payload = (event as? PayloadApplicationEvent<*>)?.payload as? ActivityEvent
            if (payload != null) {
                published += payload.activityType
                check(payload.activityType != type) { "발행 실패" }
            }
        }

    private fun createFeed(member: MemberJpaEntity, tags: List<String>): Long =
        postFeed(member, boardIdOf(), tags).statusCode(200).extract().jsonPath().getLong("data.id")

    private fun postFeed(member: MemberJpaEntity, boardId: Long, tags: List<String>): ValidatableResponse {
        val request = CreateFeedRequestDto(title = "새 피드", content = "본문", boardId = boardId, tags = tags)
        return multipart(member, Jackson2Mappers.PLAIN.writeValueAsString(request)).post("/api/v1/feeds").then()
    }

    private fun patchTags(member: MemberJpaEntity, feedId: Long, tags: List<String>): ValidatableResponse {
        val request = UpdateFeedRequestDto(null, null, null, tags, null)
        return multipart(member, Jackson2Mappers.PLAIN.writeValueAsString(request))
            .patch("/api/v1/feeds/$feedId").then()
    }

    private fun multipart(member: MemberJpaEntity, json: String) =
        RestAssured.given().headers(createAuthHeaders(member.id)).contentType(ContentType.MULTIPART)
            .multiPart(
                MultiPartSpecBuilder(json).controlName("request").mimeType("application/json")
                    .charset(Charsets.UTF_8).build()
            ).`when`()

    private fun get(member: MemberJpaEntity, path: String): ValidatableResponse =
        RestAssured.given().headers(createAuthHeaders(member.id)).`when`().get(path).then()

    private fun delete(member: MemberJpaEntity, path: String): ValidatableResponse =
        RestAssured.given().headers(createAuthHeaders(member.id)).`when`().delete(path).then()

    private fun boardIdOf(): Long = requirePersistedId(createAndSaveBoard().id, "BoardJpaEntity")

    private fun saveContest(tags: List<String>): ContestJpaEntity {
        val now = LocalDateTime.now()
        val contest = contestJpaRepository.save(
            ContestJpaEntity(
                title = "콘테스트",
                startedAt = now.minusDays(1),
                expiredAt = now.plusDays(7),
                status = ContestStatusType.ACTIVE,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
        tags.forEach { contestTagJpaRepository.save(ContestTagJpaEntity(title = it, contest = contest)) }
        return contest
    }

    private fun saveWinner(contest: ContestJpaEntity) {
        val participation = contestParticipationJpaRepository.findAll().single { it.contest.id == contest.id }
        contestWinnerJpaRepository.save(
            ContestWinnerJpaEntity(winnerRank = 1, description = "설명", contest = contest, participation = participation)
        )
    }

    private fun countRows(table: String): Int =
        jdbcTemplate.queryForObject("select count(*) from $table", Int::class.java) ?: 0

    private fun captureSql(action: () -> Unit): List<String> {
        val logger = LoggerFactory.getLogger("org.hibernate.SQL") as Logger
        val appender = ThreadNamedListAppender().apply { start() }
        val (level, additive) = logger.level to logger.isAdditive
        logger.addAppender(appender)
        logger.isAdditive = false
        logger.level = Level.DEBUG
        try {
            action()
            val events = synchronized(appender) { appender.list.toList() }
            return events.filter { it.threadName.startsWith(REQUEST_THREAD) }.map { shape(it.formattedMessage) }
                .filterNot { it == MEMBER_LOOKUP }
        } finally {
            logger.level = level
            logger.isAdditive = additive
            logger.detachAppender(appender)
        }
    }

    private fun shape(sql: String): String {
        val lower = sql.trim().lowercase().replace(WS, " ")
        val table = TABLE.find(lower.substringAfter(TABLE_KEYWORD.find(lower)?.value ?: ""))?.value
        return "${lower.substringBefore(' ')} $table"
    }

    private class ThreadNamedListAppender : ListAppender<ILoggingEvent>() {
        override fun append(event: ILoggingEvent) {
            event.threadName
            super.append(event)
        }
    }

    private companion object {
        const val MY_AWARD_FEEDS = "/api/v1/contests/my-awards/feeds"
        const val REQUEST_THREAD = "http-nio"
        const val MEMBER_LOOKUP = "select member"
        val WS = Regex("\\s+")
        val TABLE_KEYWORD = Regex("\\b(from|into|update)\\s")
        val TABLE = Regex("[a-z_]+")
        val CREATE_SQL = arrayOf(
            "select board", "insert feed", "insert feed_tag", "insert feed_tag", "select contest", "select contest_tag",
            "select contest_participation", "insert contest_participation",
            "select activity_outbox", "delete activity_outbox", "insert member_activity_count",
            "select member_activity_count", "select role", "select role",
            "select activity_outbox", "delete activity_outbox", "insert member_activity_count",
            "select member_activity_count", "select role", "select role"
        )
        val DETAIL_SQL = arrayOf(
            "select feed", "select board", "select feed_image", "select feed_tag", "select contest_tag",
            "select like_feed", "select like_feed", "select member_block", "select member_block", "select feed_comment"
        )
        val UPDATE_SQL = arrayOf(
            "select feed", "select feed", "select feed_image",
            "select feed", "select board", "select feed_image", "select feed_tag", "insert feed_tag", "insert feed_tag",
            "select feed_image", "select contest_tag", "select like_feed", "select like_feed",
            "select member_block", "select member_block", "select feed_comment", "delete feed_tag", "delete feed_tag"
        )
        val DELETE_SQL = arrayOf(
            "select feed", "select board", "select feed_image", "select like_feed_comment", "select feed_comment",
            "select like_feed",
            "select contest_participation", "select contest_winner", "select feed_tag",
            "delete contest_winner", "delete contest_participation", "delete feed_tag", "update board", "delete feed"
        )
        val NO_AWARD_SQL = arrayOf(
            "select contest_winner"
        )
        val AWARD_SQL = arrayOf(
            "select contest_winner", "select contest_participation", "select feed", "select board", "select feed",
            "select feed_tag",
            "select member_block", "select member_block", "select feed_comment", "select feed", "select feed_image",
            "select contest_tag", "select board", "select like_feed", "select feed_comment", "select like_feed"
        )
        val AWARD_BEYOND_SQL = arrayOf(
            "select contest_winner", "select contest_participation", "select feed", "select board"
        )
    }
}
