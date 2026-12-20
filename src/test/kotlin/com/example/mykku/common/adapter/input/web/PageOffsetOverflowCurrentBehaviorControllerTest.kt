package com.example.mykku.common.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestWinnerJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestWinnerJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import java.nio.charset.StandardCharsets.UTF_8
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("현재 동작 - page×size가 Int 최대값을 넘는 목록 요청: DB 페이징 목록은 500 C402, 앞선 검사가 먼저, 내 수상 피드는 Int 래핑 (BUG-11)")
class PageOffsetOverflowCurrentBehaviorControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var contestWinnerJpaRepository: ContestWinnerJpaRepository

    private lateinit var fixture: Fixture

    @BeforeEach
    fun setUpFixture() {
        val member = createAndSaveMember(memberId = "overflowme", email = "overflowme@example.com", socialId = "ovme")
        val board = createAndSaveBoard()
        val feed = saveFeed(member, board.id!!)
        val dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "페이지 덕담", content = "페이지 덕담 내용", date = DAILY_MESSAGE_DATE)
        )
        fixture = Fixture(member, board.id!!, feed.id!!, dailyMessage.id!!)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(PagedList::class)
    fun `현재 동작 - DB에서 페이지를 자르는 목록은 page×size가 Int 최대값을 넘으면 500 C402이고 바로 아래 page는 200이다`(
        list: PagedList
    ) {
        assertServerError(request(list, FIRST_OVERFLOW_PAGE, OVERFLOW_SIZE))

        assertThat(request(list, LARGEST_SAFE_PAGE, OVERFLOW_SIZE).statusCode).isEqualTo(200)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("precheckFailures")
    fun `현재 동작 - 대상 존재·검색어 검사가 실패하면 page×size가 Int 최대값을 넘어도 그 검사의 에러가 먼저다`(
        case: PrecheckCase
    ) {
        val response = RestAssured.given()
            .queryParams(case.query)
            .queryParam("page", FIRST_OVERFLOW_PAGE)
            .queryParam("size", OVERFLOW_SIZE)
            .get(case.path, *case.target.idIn(fixture))

        assertError(response, case.error)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("authRequiredPaths")
    fun `현재 동작 - 인증 필수 목록은 토큰이 없으면 page×size가 Int 최대값을 넘어도 401 AU201이 먼저다`(path: String) {
        val response = RestAssured.given()
            .queryParam("page", FIRST_OVERFLOW_PAGE)
            .queryParam("size", OVERFLOW_SIZE)
            .get(path)

        assertError(response, AuthErrorCode.UNAUTHORIZED)
    }

    @Test
    fun `현재 동작 - 수상 이력이 있으면 내 수상 피드는 page×size가 Int 곱셈에서 음수로 넘어가는 page=8388608&size=256에 500 C402다`() {
        val winner = saveAwardWinner()

        assertServerError(myAwardFeeds(winner, NEGATIVE_WRAP_PAGE, WRAP_SIZE))
    }

    @Test
    fun `현재 동작 - 수상 이력이 있어도 page×size가 Int 곱셈에서 피드 수 이상 양수로 넘어가는 page=4294968&size=1000은 200 빈 목록이다`() {
        val winner = saveAwardWinner()

        myAwardFeeds(winner, POSITIVE_WRAP_PAGE, OVERFLOW_SIZE).then()
            .statusCode(200)
            .body("data.feeds.size()", equalTo(0))
            .body("data.totalElements", equalTo(1))
            .body("data.currentPage", equalTo(POSITIVE_WRAP_PAGE))
    }

    @ParameterizedTest(name = "page={0}, size={1}")
    @CsvSource("2147484,1000", "8388608,256", "16777216,256")
    fun `현재 동작 - 수상 이력이 없으면 내 수상 피드는 page×size가 Int 최대값을 넘어도 200 빈 목록이다`(page: Int, size: Int) {
        myAwardFeeds(fixture.member, page, size).then()
            .statusCode(200)
            .body("data.feeds.size()", equalTo(0))
            .body("data.totalElements", equalTo(0))
            .body("data.currentPage", equalTo(page))
    }

    private fun request(list: PagedList, page: Int, size: Int): Response {
        val spec = RestAssured.given()
            .queryParams(list.query)
            .queryParam("page", page)
            .queryParam("size", size)
        if (list.auth) {
            spec.headers(createAuthHeaders(fixture.member.id))
        }
        return spec.get(list.path, *list.target.idIn(fixture))
    }

    private fun myAwardFeeds(member: MemberJpaEntity, page: Int, size: Int): Response =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .queryParam("page", page)
            .queryParam("size", size)
            .get(MY_AWARD_FEEDS)

    private fun assertServerError(response: Response) {
        val error = CommonErrorCode.INTERNAL_SERVER_ERROR
        assertThat(response.statusCode).isEqualTo(error.status.value())
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8))
            .isEqualTo("""{"code":"${error.code}","message":"${error.message}"}""")
    }

    private fun assertError(response: Response, error: DomainErrorCode) {
        response.then()
            .statusCode(error.status.value())
            .body("code", equalTo(error.code))
            .body("message", equalTo(error.message))
    }

    private fun saveFeed(member: MemberJpaEntity, boardId: Long): FeedJpaEntity = feedJpaRepository.save(
        FeedJpaEntity(
            title = "페이지 피드",
            content = "페이지 피드 본문",
            member = member,
            board = boardJpaRepository.findById(boardId).orElseThrow()
        )
    )

    private fun saveAwardWinner(): MemberJpaEntity {
        val winner = createAndSaveMember(memberId = "overflowwin", email = "ovwin@example.com", socialId = "ovwin")
        val feed = saveFeed(winner, fixture.boardId)
        val participation = contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = winner, contest = saveContest(), feed = feed)
        )
        contestWinnerJpaRepository.save(
            ContestWinnerJpaEntity(winnerRank = 1, contest = participation.contest, participation = participation)
        )
        return winner
    }

    private fun saveContest(): ContestJpaEntity = contestJpaRepository.save(
        ContestJpaEntity(
            title = "페이지 콘테스트",
            startedAt = CONTEST_EXPIRED_AT.minusDays(30),
            expiredAt = CONTEST_EXPIRED_AT,
            status = ContestStatusType.WINNER_SELECTED,
            thumbnailUrl = "https://example.com/contests/overflow.jpg"
        )
    )

    data class Fixture(val member: MemberJpaEntity, val boardId: Long, val feedId: Long, val dailyMessageId: Long)

    enum class Target {
        NONE, BOARD, FEED, DAILY_MESSAGE, MISSING;

        fun idIn(fixture: Fixture): Array<Any> = when (this) {
            NONE -> emptyArray()
            BOARD -> arrayOf(fixture.boardId)
            FEED -> arrayOf(fixture.feedId)
            DAILY_MESSAGE -> arrayOf(fixture.dailyMessageId)
            MISSING -> arrayOf(MISSING_ID)
        }
    }

    enum class PagedList(
        val path: String,
        val target: Target,
        val auth: Boolean,
        val query: Map<String, String> = emptyMap()
    ) {
        FAN_NOTES("/api/v1/fan-notes", Target.NONE, false),
        NOTICES("/api/v1/notices", Target.NONE, false),
        DAILY_MESSAGES("/api/v1/daily-messages", Target.NONE, false, mapOf("date" to "2026-01-01")),
        DAILY_MESSAGE_COMMENTS("/api/v1/daily-messages/{id}/comments", Target.DAILY_MESSAGE, false),
        FEED_COMMENTS("/api/v1/feeds/{id}/comments", Target.FEED, false),
        BOARD_FEEDS("/api/v1/boards/{id}/feeds", Target.BOARD, false),
        SEARCH_BOARD_FEEDS("/api/v1/search/feeds/boards/{id}", Target.BOARD, false, mapOf("keyword" to "페이지")),
        MEMBER_FEEDS("/api/v1/members/me/feeds", Target.NONE, true),
        LIKED_BOARDS("/api/v1/likes/boards", Target.NONE, true),
        NOTIFICATIONS("/api/v1/notifications", Target.NONE, true),
        UNREAD_NOTIFICATIONS("/api/v1/notifications/unread", Target.NONE, true),
        BLOCKED_MEMBERS("/api/v1/blocks/members", Target.NONE, true),
        BLOCKED_KEYWORDS("/api/v1/blocks/keywords", Target.NONE, true),
        CONTESTS("/api/v1/contests", Target.NONE, true),
        EVENTS("/api/v1/events", Target.NONE, true),
        MEMBER_CONTESTS("/api/v1/members/me/contests", Target.NONE, true),
        MEMBER_EVENTS("/api/v1/members/me/events", Target.NONE, true),
        MY_AWARD_CONTESTS("/api/v1/contests/my-awards", Target.NONE, true),
        MY_AWARD_EVENTS("/api/v1/events/my-awards", Target.NONE, true)
    }

    data class PrecheckCase(
        val name: String,
        val path: String,
        val target: Target,
        val error: DomainErrorCode,
        val query: Map<String, String> = emptyMap()
    ) {
        override fun toString(): String = name
    }

    companion object {
        private const val FIRST_OVERFLOW_PAGE = 2_147_484
        private const val LARGEST_SAFE_PAGE = 2_147_483
        private const val OVERFLOW_SIZE = 1000
        private const val NEGATIVE_WRAP_PAGE = 8_388_608
        private const val POSITIVE_WRAP_PAGE = 4_294_968
        private const val WRAP_SIZE = 256
        private const val MISSING_ID = 999_999L
        private const val MY_AWARD_FEEDS = "/api/v1/contests/my-awards/feeds"
        private val DAILY_MESSAGE_DATE: LocalDate = LocalDate.of(2025, 12, 31)
        private val CONTEST_EXPIRED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 31, 23, 59, 59)

        @JvmStatic
        fun precheckFailures(): List<PrecheckCase> = notFoundCases() + keywordCases()

        private fun notFoundCases(): List<PrecheckCase> = listOf(
            PrecheckCase("없는 피드의 댓글 목록 404 FD001", PagedList.FEED_COMMENTS.path, Target.MISSING,
                FeedErrorCode.FEED_NOT_FOUND),
            PrecheckCase("없는 하루 덕담의 댓글 목록 404 DM001", PagedList.DAILY_MESSAGE_COMMENTS.path, Target.MISSING,
                DailyMessageErrorCode.DAILY_MESSAGE_NOT_FOUND),
            PrecheckCase("없는 게시판의 피드 목록 404 BO001", PagedList.BOARD_FEEDS.path, Target.MISSING,
                BoardErrorCode.BOARD_NOT_FOUND),
            PrecheckCase("없는 게시판 안 검색 404 BO001", PagedList.SEARCH_BOARD_FEEDS.path, Target.MISSING,
                BoardErrorCode.BOARD_NOT_FOUND, mapOf("keyword" to "페이지"))
        )

        private fun keywordCases(): List<PrecheckCase> = listOf(
            PrecheckCase("있는 게시판 안 공백 검색어 400 FD109", PagedList.SEARCH_BOARD_FEEDS.path, Target.BOARD,
                FeedErrorCode.SEARCH_KEYWORD_EMPTY, mapOf("keyword" to "   ")),
            PrecheckCase("없는 게시판 안 공백 검색어 400 FD109", PagedList.SEARCH_BOARD_FEEDS.path, Target.MISSING,
                FeedErrorCode.SEARCH_KEYWORD_EMPTY, mapOf("keyword" to "   ")),
            PrecheckCase("있는 게시판 안 51자 검색어 400 FD110", PagedList.SEARCH_BOARD_FEEDS.path, Target.BOARD,
                FeedErrorCode.SEARCH_KEYWORD_TOO_LONG, mapOf("keyword" to "a".repeat(51)))
        )

        @JvmStatic
        fun authRequiredPaths(): List<String> =
            PagedList.entries.filter { it.auth }.map { it.path } + MY_AWARD_FEEDS
    }
}
