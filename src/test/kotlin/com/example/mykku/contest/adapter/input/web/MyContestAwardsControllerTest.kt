package com.example.mykku.contest.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestWinnerJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestWinnerJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("내 수상 API 3종 회원 필터·정렬·중복 제거 통합 테스트")
class MyContestAwardsControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var contestWinnerJpaRepository: ContestWinnerJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("내 수상 콘테스트 목록 조회 - 다른 회원 수상은 빼고 수상자 선정 시각 최신순으로 수상 1건당 1항목과 페이지 메타를 준다")
    fun `getMyAwardContests - 다른 회원 수상은 빼고 선정 시각 최신순으로 수상 1건당 1항목을 준다`() {
        val awards = saveAwards()
        val awardsNewestFirst = listOf(awards.latest, awards.second, awards.third, awards.oldest)
        val feedsOfThoseAwards = with(awards.feeds) { listOf(twiceAwarded, twiceAwarded, middle, newest) }

        requestAs(awards.me, MY_AWARDS)
            .statusCode(200)
            .body("data.content.contestId", contains(*contestIdsOf(awardsNewestFirst)))
            .body("data.content.contestTitle", contains(*awardsNewestFirst.map { it.contestTitle }.toTypedArray()))
            .body("data.content.thumbnailUrl", contains(*awardsNewestFirst.map { it.thumbnailUrl }.toTypedArray()))
            .body("data.content.feedId", contains(*idsOf(feedsOfThoseAwards)))
            .body("data.page", equalTo(0))
            .body("data.size", equalTo(20))
            .body("data.totalElements", equalTo(4))
            .body("data.totalPages", equalTo(1))
            .body("data.isLast", equalTo(true))
    }

    @Test
    @DisplayName("내 수상 콘테스트 목록 조회 - size=2이면 수상자 선정 시각 최신순으로 page 0·1을 나누고 마지막 페이지만 isLast=true다")
    fun `getMyAwardContests - 선정 시각 최신순으로 size 2씩 page 0·1을 나눈다`() {
        val awards = saveAwards()

        assertAwardPage(awards.me, page = 0, expected = listOf(awards.latest, awards.second), isLast = false)
        assertAwardPage(awards.me, page = 1, expected = listOf(awards.third, awards.oldest), isLast = true)
    }

    @Test
    @DisplayName("내 수상 미리보기 조회 - 다른 회원 수상은 빼고 수상자 선정 시각 최신 3건의 콘테스트 ID와 콘테스트 썸네일만 준다")
    fun `getMyAwardsPreview - 다른 회원 수상은 빼고 선정 시각 최신 3건만 준다`() {
        val awards = saveAwards()
        val latestThree = listOf(awards.latest, awards.second, awards.third)

        requestAs(awards.me, MY_AWARDS_PREVIEW)
            .statusCode(200)
            .body("data.contestId", contains(*contestIdsOf(latestThree)))
            .body("data.thumbnailUrl", contains(*latestThree.map { it.thumbnailUrl }.toTypedArray()))
    }

    @Test
    @DisplayName("내 수상 피드 목록 조회 - 다른 회원 수상은 빼고 두 콘테스트에서 수상한 피드도 한 번만 피드 작성일 최신순으로 주며 totalElements는 고유 피드 수다")
    fun `getMyAwardFeeds - 같은 피드는 한 번만 피드 작성일 최신순으로 주고 totalElements는 고유 피드 수다`() {
        val awards = saveAwards()
        val feeds = awards.feeds

        requestAs(awards.me, MY_AWARD_FEEDS)
            .statusCode(200)
            .body("data.feeds.id", contains(*idsOf(listOf(feeds.newest, feeds.middle, feeds.twiceAwarded))))
            .body("data.currentPage", equalTo(0))
            .body("data.totalPages", equalTo(1))
            .body("data.totalElements", equalTo(3))
            .body("data.size", equalTo(20))
            .body("data.hasNext", equalTo(false))
            .body("data.hasPrevious", equalTo(false))
    }

    @Test
    @DisplayName("내 수상 피드 목록 조회 - size=2이면 page 0은 최신 피드 2건과 hasNext=true, page 1은 남은 1건과 hasPrevious=true를 준다")
    fun `getMyAwardFeeds - 피드 작성일 최신순으로 size 2씩 page 0·1을 나눈다`() {
        val awards = saveAwards()
        val feeds = awards.feeds

        assertFeedPage(awards.me, FeedPage(0, listOf(feeds.newest, feeds.middle), hasNext = true, hasPrevious = false))
        assertFeedPage(awards.me, FeedPage(1, listOf(feeds.twiceAwarded), hasNext = false, hasPrevious = true))
    }

    @Test
    @DisplayName("내 수상 피드 목록 조회 - size가 고유 피드 수를 나누어떨어지게 하면 totalPages에 빈 페이지를 더하지 않고 마지막 페이지의 hasNext는 false다")
    fun `getMyAwardFeeds - 고유 피드 수가 size의 배수여도 totalPages와 hasNext는 남는 페이지를 세지 않는다`() {
        val awards = saveAwards()
        val feeds = awards.feeds

        requestAs(awards.me, MY_AWARD_FEEDS, mapOf("size" to 3))
            .statusCode(200)
            .body("data.feeds.id", contains(*idsOf(listOf(feeds.newest, feeds.middle, feeds.twiceAwarded))))
            .body("data.totalPages", equalTo(1))
            .body("data.hasNext", equalTo(false))
        requestAs(awards.me, MY_AWARD_FEEDS, mapOf("page" to 2, "size" to 1))
            .statusCode(200)
            .body("data.feeds.id", contains(*idsOf(listOf(feeds.twiceAwarded))))
            .body("data.totalPages", equalTo(3))
            .body("data.hasNext", equalTo(false))
            .body("data.hasPrevious", equalTo(true))
    }

    @ParameterizedTest(name = "page={0}, size={1}")
    @CsvSource("2147483,1000,1", "2147483647,1,3")
    @DisplayName("내 수상 피드 목록 조회 - page×size는 Int 최대값 이하이고 (page+1)×size만 넘는 page는 200 빈 목록·hasNext=false다 (BUG-45)")
    fun `getMyAwardFeeds - (page+1)×size만 Int 최대값을 넘으면 빈 목록에 hasNext=false다`(page: Int, size: Int, pages: Int) {
        requestAs(saveAwards().me, MY_AWARD_FEEDS, mapOf("page" to page, "size" to size))
            .statusCode(200)
            .body("data.feeds.size()", equalTo(0))
            .body("data.currentPage", equalTo(page))
            .body("data.totalPages", equalTo(pages))
            .body("data.totalElements", equalTo(3))
            .body("data.hasNext", equalTo(false))
            .body("data.hasPrevious", equalTo(true))
    }

    private fun assertAwardPage(me: MemberJpaEntity, page: Int, expected: List<Award>, isLast: Boolean) {
        requestAs(me, MY_AWARDS, mapOf("page" to page, "size" to 2))
            .statusCode(200)
            .body("data.content.contestId", contains(*contestIdsOf(expected)))
            .body("data.page", equalTo(page))
            .body("data.size", equalTo(2))
            .body("data.totalElements", equalTo(4))
            .body("data.totalPages", equalTo(2))
            .body("data.isLast", equalTo(isLast))
    }

    private fun assertFeedPage(me: MemberJpaEntity, expected: FeedPage) {
        requestAs(me, MY_AWARD_FEEDS, mapOf("page" to expected.page, "size" to 2))
            .statusCode(200)
            .body("data.feeds.id", contains(*idsOf(expected.feeds)))
            .body("data.currentPage", equalTo(expected.page))
            .body("data.totalPages", equalTo(2))
            .body("data.totalElements", equalTo(3))
            .body("data.size", equalTo(2))
            .body("data.hasNext", equalTo(expected.hasNext))
            .body("data.hasPrevious", equalTo(expected.hasPrevious))
    }

    private fun requestAs(
        member: MemberJpaEntity,
        path: String,
        params: Map<String, Int> = emptyMap()
    ): ValidatableResponse {
        return RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .queryParams(params)
            .`when`()
            .get(path)
            .then()
    }

    private fun saveAwards(): Awards {
        val other = saveMember("other", "다른회원")
        val me = saveMember("me", "요청자")
        val feeds = saveMyFeeds(me)
        saveContest("no-entry")
        val otherEntry = enter(other, saveFeed(other, "다른 회원 수상 피드", hoursBeforeBase = 12), "other")
        val awards = saveMyAwards(me, feeds)
        win(otherEntry, awardHour = 5)
        return awards
    }

    private fun saveMember(memberId: String, nickname: String): MemberJpaEntity = createAndSaveMember(
        memberId = memberId,
        nickname = nickname,
        email = "$memberId@example.com",
        socialId = "$memberId-social"
    )

    private fun saveMyFeeds(me: MemberJpaEntity): MyFeeds {
        val twiceAwarded = saveFeed(me, "두 콘테스트에서 수상한 피드", hoursBeforeBase = 72)
        val newest = saveFeed(me, "가장 최근에 쓴 수상 피드", hoursBeforeBase = 24)
        val middle = saveFeed(me, "중간에 쓴 수상 피드", hoursBeforeBase = 48)
        return MyFeeds(twiceAwarded = twiceAwarded, newest = newest, middle = middle)
    }

    private fun saveMyAwards(me: MemberJpaEntity, feeds: MyFeeds): Awards {
        val second = win(enter(me, feeds.twiceAwarded, "second"), awardHour = 3)
        val oldest = win(enter(me, feeds.newest, "oldest"), awardHour = 1)
        val latest = win(enter(me, feeds.twiceAwarded, "latest"), awardHour = 4)
        val third = win(enter(me, feeds.middle, "third"), awardHour = 2)
        return Awards(me, feeds, latest = latest, second = second, third = third, oldest = oldest)
    }

    private fun saveFeed(author: MemberJpaEntity, title: String, hoursBeforeBase: Long): FeedJpaEntity {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = title, content = "내용", board = createAndSaveBoard(), member = author)
        )
        jdbcTemplate.update(UPDATE_FEED_CREATED_AT, BASE_TIME.minusHours(hoursBeforeBase), feed.id)
        return feed
    }

    private fun saveContest(slug: String): ContestJpaEntity {
        return contestJpaRepository.save(
            ContestJpaEntity(
                title = "$slug 콘테스트",
                startedAt = BASE_TIME.minusDays(30),
                expiredAt = BASE_TIME.minusHours(6),
                status = ContestStatusType.WINNER_SELECTED,
                thumbnailUrl = "https://example.com/contests/$slug.jpg"
            )
        )
    }

    private fun enter(member: MemberJpaEntity, feed: FeedJpaEntity, slug: String): ContestParticipationJpaEntity {
        return contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = member, contest = saveContest(slug), feed = feed)
        )
    }

    private fun win(participation: ContestParticipationJpaEntity, awardHour: Long): Award {
        val winner = contestWinnerJpaRepository.save(
            ContestWinnerJpaEntity(
                winnerRank = 1,
                description = "수상 설명",
                contest = participation.contest,
                participation = participation
            )
        )
        jdbcTemplate.update(UPDATE_WINNER_CREATED_AT, BASE_TIME.plusHours(awardHour), winner.id)
        val contest = participation.contest
        return Award(contest.id!!.toInt(), contestTitle = contest.title, thumbnailUrl = contest.thumbnailUrl)
    }

    private fun contestIdsOf(awards: List<Award>): Array<Int> = awards.map { it.contestId }.toTypedArray()

    private fun idsOf(feeds: List<FeedJpaEntity>): Array<Int> = feeds.map { it.id!!.toInt() }.toTypedArray()

    private data class Award(val contestId: Int, val contestTitle: String, val thumbnailUrl: String)

    private data class MyFeeds(val twiceAwarded: FeedJpaEntity, val newest: FeedJpaEntity, val middle: FeedJpaEntity)

    private data class Awards(
        val me: MemberJpaEntity,
        val feeds: MyFeeds,
        val latest: Award,
        val second: Award,
        val third: Award,
        val oldest: Award
    )

    private data class FeedPage(
        val page: Int,
        val feeds: List<FeedJpaEntity>,
        val hasNext: Boolean,
        val hasPrevious: Boolean
    )

    private companion object {
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        const val UPDATE_WINNER_CREATED_AT = "UPDATE contest_winner SET created_at = ? WHERE id = ?"
        const val UPDATE_FEED_CREATED_AT = "UPDATE feed SET created_at = ? WHERE id = ?"
        const val MY_AWARDS = "/api/v1/contests/my-awards"
        const val MY_AWARDS_PREVIEW = "/api/v1/contests/my-awards/preview"
        const val MY_AWARD_FEEDS = "/api/v1/contests/my-awards/feeds"
    }
}
