package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestTagJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestTagJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.Jackson2Mappers
import com.example.mykku.util.UncheckedRowDelete
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationEvent
import org.springframework.context.ApplicationListener
import org.springframework.context.PayloadApplicationEvent
import org.springframework.context.event.ApplicationEventMulticaster
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("피드의 콘테스트 메타데이터와 공개 상태 - isContest는 공개 콘테스트 태그만(FD1), 자동 참여는 작성자에게 보이는 콘테스트만(FD2)")
class FeedContestVisibilityControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestTagJpaRepository: ContestTagJpaRepository

    @Autowired
    private lateinit var applicationEventMulticaster: ApplicationEventMulticaster

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var general: MemberJpaEntity
    private lateinit var tester: MemberJpaEntity
    private var boardId: Long = 0

    @BeforeEach
    fun setUp() {
        general = createAndSaveMember(memberId = "general01", email = "general@example.com", socialId = "general")
        tester = createAndSaveMember(memberId = "tester01", email = "tester@example.com", socialId = "tester")
        markTester(tester.id)
        boardId = createAndSaveBoard().id!!
    }

    @Nested
    @DisplayName("FD1 isContest")
    inner class IsContest {

        @Test
        @DisplayName("테스터만·비공개 콘테스트를 그 태그로 만들어도 그 태그를 단 공개 피드의 게시판 목록·상세 응답은 바이트 그대로다")
        fun `숨긴 콘테스트를 만들어도 공개 피드 응답이 같다`() {
            val feedId = createFeed(general, listOf(HIDDEN_TAG, "일반태그"))
            val before = feedBodies(general, feedId)

            saveContest(TESTER_ONLY, listOf(HIDDEN_TAG))
            saveContest(PRIVATE, listOf(HIDDEN_TAG))

            assertThat(feedBodies(general, feedId)).isEqualTo(before)
            assertThat(contestTags(tester, feedId)).containsEntry(HIDDEN_TAG, false)
        }

        @Test
        @DisplayName("콘테스트가 공개되면 그때부터 그 태그는 isContest 참이다(공개 콘테스트만 센다)")
        fun `공개 콘테스트 태그는 참`() {
            val feedId = createFeed(general, listOf(HIDDEN_TAG, "일반태그"))
            val contestId = saveContest(TESTER_ONLY, listOf(HIDDEN_TAG))

            jdbcTemplate.update("UPDATE contest SET visibility = 'PUBLIC' WHERE id = ?", contestId)

            assertThat(contestTags(general, feedId)).containsEntry(HIDDEN_TAG, true).containsEntry("일반태그", false)
        }

        @Test
        @DisplayName("콘테스트 행이 없는 고아 태그(외래 키 검사를 끄고 지운 상태)는 지금처럼 누구에게나 isContest 참이다")
        fun `고아 콘테스트 태그는 지금처럼 참`() {
            val feedId = createFeed(general, listOf(ORPHAN_TAG))
            val contestId = saveContest(PUBLIC, listOf(ORPHAN_TAG))

            assertThat(UncheckedRowDelete(jdbcTemplate).delete("contest", contestId)).isEqualTo(1)

            assertThat(contestTags(general, feedId)).containsEntry(ORPHAN_TAG, true)
            assertThat(contestTags(tester, feedId)).containsEntry(ORPHAN_TAG, true)
        }
    }

    @Nested
    @DisplayName("FD2 피드 작성 때 자동 참여")
    inner class AutoParticipation {

        @Test
        @DisplayName("일반 회원이 숨긴 콘테스트 태그로 쓰면 참여 행과 CONTEST_PARTICIPATE가 없고 작성 응답은 지금과 같다")
        fun `일반 회원은 숨긴 콘테스트에 참여하지 않는다`() {
            val testerOnly = saveContest(TESTER_ONLY, listOf(HIDDEN_TAG))
            val published = mutableListOf<ActivityType>()

            val response = capturing(published) { postFeed(general, listOf(HIDDEN_TAG)) }

            assertThat(response.statusCode).isEqualTo(200)
            assertThat(response.jsonPath().getList<String>("data.tags")).containsExactly(HIDDEN_TAG)
            assertThat(participations(testerOnly)).isZero()
            assertThat(published).containsExactly(ActivityType.FEED_UPLOAD)
        }

        @Test
        @DisplayName("테스터가 쓰면 테스터만 콘테스트에는 참여가 기록되고 비공개 콘테스트에는 기록되지 않는다")
        fun `테스터는 테스터만 콘테스트에 참여한다`() {
            val testerOnly = saveContest(TESTER_ONLY, listOf(HIDDEN_TAG))
            val private = saveContest(PRIVATE, listOf(PRIVATE_TAG))
            val published = mutableListOf<ActivityType>()

            capturing(published) { postFeed(tester, listOf(HIDDEN_TAG, PRIVATE_TAG)) }

            assertThat(participations(testerOnly)).isEqualTo(1)
            assertThat(participations(private)).isZero()
            assertThat(published).containsExactly(ActivityType.FEED_UPLOAD, ActivityType.CONTEST_PARTICIPATE)
        }

        @Test
        @DisplayName("일반 회원이 공개 콘테스트 태그로 쓰면 지금처럼 참여가 기록된다")
        fun `공개 콘테스트는 지금처럼 참여한다`() {
            val public = saveContest(PUBLIC, listOf(PUBLIC_TAG))

            postFeed(general, listOf(PUBLIC_TAG))

            assertThat(participations(public)).isEqualTo(1)
        }

        @Test
        @DisplayName("비공개일 때 쓴 피드는 콘테스트를 공개로 바꾼 뒤에도 참여로 잡히지 않는다(소급하지 않는다)")
        fun `숨긴 기간의 피드는 소급하지 않는다`() {
            val contestId = saveContest(PRIVATE, listOf(HIDDEN_TAG))
            postFeed(general, listOf(HIDDEN_TAG))

            jdbcTemplate.update("UPDATE contest SET visibility = 'PUBLIC' WHERE id = ?", contestId)

            assertThat(participations(contestId)).isZero()
            postFeed(general, listOf(HIDDEN_TAG))
            assertThat(participations(contestId)).isEqualTo(1)
        }
    }

    @Nested
    @DisplayName("CT1 게시판 공개 상태와 자동 참여(D9) - 테스터만 게시판 글은 테스터만 콘테스트에만 참여한다")
    inner class BoardVisibility {

        private var testerBoardId: Long = 0

        @BeforeEach
        fun setUpBoard() {
            testerBoardId = createAndSaveBoard(title = "테스터 게시판").id!!
            jdbcTemplate.update("UPDATE board SET visibility = 'TESTER_ONLY' WHERE id = ?", testerBoardId)
        }

        @Test
        @DisplayName("테스터가 테스터만 게시판에 공개 콘테스트 태그로 쓰면 참여 행과 CONTEST_PARTICIPATE가 없고, 테스터만 콘테스트에는 참여한다")
        fun `테스터만 게시판 글은 공개 콘테스트에 참여하지 않는다`() {
            val public = saveContest(PUBLIC, listOf(PUBLIC_TAG))
            val testerOnly = saveContest(TESTER_ONLY, listOf(HIDDEN_TAG))
            val published = mutableListOf<ActivityType>()

            val response = capturing(published) { postFeed(tester, listOf(PUBLIC_TAG, HIDDEN_TAG), testerBoardId) }

            assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
            assertThat(participations(public)).isZero()
            assertThat(participations(testerOnly)).isEqualTo(1)
            assertThat(published).containsExactly(ActivityType.FEED_UPLOAD, ActivityType.CONTEST_PARTICIPATE)
        }

        @Test
        @DisplayName("테스터만 게시판을 공개로 바꿔도 그 게시판에 쓴 글은 공개 콘테스트에 소급 참여하지 않는다")
        fun `게시판을 공개로 바꿔도 소급하지 않는다`() {
            val public = saveContest(PUBLIC, listOf(PUBLIC_TAG))
            postFeed(tester, listOf(PUBLIC_TAG), testerBoardId)

            jdbcTemplate.update("UPDATE board SET visibility = 'PUBLIC' WHERE id = ?", testerBoardId)

            assertThat(participations(public)).isZero()
        }

        @Test
        @DisplayName("공개 게시판 글은 지금처럼 테스터의 공개·테스터만 콘테스트 모두에 참여한다")
        fun `공개 게시판 글은 지금처럼`() {
            val public = saveContest(PUBLIC, listOf(PUBLIC_TAG))
            val testerOnly = saveContest(TESTER_ONLY, listOf(HIDDEN_TAG))

            postFeed(tester, listOf(PUBLIC_TAG, HIDDEN_TAG), boardId)

            assertThat(participations(public)).isEqualTo(1)
            assertThat(participations(testerOnly)).isEqualTo(1)
        }
    }

    private fun feedBodies(member: MemberJpaEntity, feedId: Long): List<String> = listOf(
        body(get(member, "/api/v1/boards/$boardId/feeds")),
        body(get(member, "/api/v1/feeds/$feedId"))
    )

    private fun contestTags(member: MemberJpaEntity, feedId: Long): Map<String, Boolean> {
        val tags = get(member, "/api/v1/feeds/$feedId").jsonPath().getList<Map<String, Any>>("data.tags")
        return tags.associate { it.getValue("title") as String to it.getValue("isContest") as Boolean }
    }

    private fun createFeed(member: MemberJpaEntity, tags: List<String>): Long {
        val response = postFeed(member, tags)
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response.jsonPath().getLong("data.id")
    }

    private fun postFeed(member: MemberJpaEntity, tags: List<String>, targetBoardId: Long = boardId): Response {
        val request = CreateFeedRequestDto(title = "새 피드", content = "본문", boardId = targetBoardId, tags = tags)
        val part = MultiPartSpecBuilder(Jackson2Mappers.PLAIN.writeValueAsString(request)).controlName("request")
            .mimeType("application/json").charset(Charsets.UTF_8).build()
        return RestAssured.given().headers(createAuthHeaders(member.id)).contentType(ContentType.MULTIPART)
            .multiPart(part).post("/api/v1/feeds")
    }

    private fun capturing(published: MutableList<ActivityType>, action: () -> Response): Response {
        val listener = ApplicationListener<ApplicationEvent> { event ->
            ((event as? PayloadApplicationEvent<*>)?.payload as? ActivityEvent)?.let { published += it.activityType }
        }
        applicationEventMulticaster.addApplicationListener(listener)
        try {
            return action()
        } finally {
            applicationEventMulticaster.removeApplicationListener(listener)
        }
    }

    private fun saveContest(visibility: String, tags: List<String>): Long {
        val now = LocalDateTime.now()
        val contest = contestJpaRepository.save(
            ContestJpaEntity(
                title = "콘테스트", startedAt = now.minusDays(1), expiredAt = now.plusDays(7),
                status = ContestStatusType.ACTIVE, thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
        tags.forEach { contestTagJpaRepository.save(ContestTagJpaEntity(title = it, contest = contest)) }
        jdbcTemplate.update("UPDATE contest SET visibility = ? WHERE id = ?", visibility, contest.id)
        return contest.id!!
    }

    private fun participations(contestId: Long): Int = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM contest_participation WHERE contest_id = ?", Int::class.java, contestId
    )!!

    private fun get(member: MemberJpaEntity, path: String): Response =
        RestAssured.given().headers(createAuthHeaders(member.id)).get(path)

    private fun body(response: Response): String {
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return String(response.asByteArray(), Charsets.UTF_8)
    }

    private companion object {
        const val PRIVATE = "PRIVATE"
        const val TESTER_ONLY = "TESTER_ONLY"
        const val PUBLIC = "PUBLIC"
        const val HIDDEN_TAG = "숨김태그"
        const val PRIVATE_TAG = "비공개태그"
        const val PUBLIC_TAG = "공개태그"
        const val ORPHAN_TAG = "고아태그"
    }
}
