package com.example.mykku.contest.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestWinnerJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestWinnerJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.feed.adapter.output.persistence.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasKey
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("수상작 목록·상세 상태 필터·순위·대표 이미지 통합 테스트")
class ContestWinnersOrderControllerTest : BaseControllerTest() {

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
    @DisplayName(
        "수상작 목록 조회 - 순위 역순으로 저장한 수상자도 winnerRank 오름차순이고 " +
            "feedImageUrl은 수상 피드의 첫 이미지(ORDER BY 없는 조회의 관측 순서인 최소 id 이미지)다"
    )
    fun `getContestsWithWinners - winners는 winnerRank 오름차순이고 feedImageUrl은 수상 피드의 최소 id 이미지다`() {
        val podium = savePodium()

        requestWinners()
            .statusCode(200)
            .body("data.contests.contestId", contains(podium.contestId))
            .body("data.contests[0].winners.winnerRank", contains(1, 2, 3))
            .body("data.contests[0].winners.winnerId", contains(*podium.winnerIds.toTypedArray()))
            .body("data.contests[0].winners.feedImageUrl", contains(*podium.firstImageUrls.toTypedArray()))
    }

    @Test
    @DisplayName(
        "수상작 상세 조회 - 순위 역순으로 저장한 수상자도 winnerRank 오름차순이고 " +
            "feedImageUrl은 수상 피드의 첫 이미지(ORDER BY 없는 조회의 관측 순서인 최소 id 이미지)다"
    )
    fun `getContestWinnerDetail - winners는 winnerRank 오름차순이고 feedImageUrl은 수상 피드의 최소 id 이미지다`() {
        val podium = savePodium()

        requestWinnerDetail(podium.contestId)
            .statusCode(200)
            .body("data.contestId", equalTo(podium.contestId))
            .body("data.winners.winnerRank", contains(1, 2, 3))
            .body("data.winners.winnerId", contains(*podium.winnerIds.toTypedArray()))
            .body("data.winners.feedId", contains(*podium.feedIds.toTypedArray()))
            .body("data.winners.feedImageUrl", contains(*podium.firstImageUrls.toTypedArray()))
    }

    @Test
    @DisplayName("수상작 목록 조회 - 수상자가 0명인 WINNER_SELECTED 콘테스트는 빠지고 수상자가 있는 WINNER_SELECTED 콘테스트만 준다")
    fun `getContestsWithWinners - 수상자가 0명인 WINNER_SELECTED 콘테스트는 목록에서 빠진다`() {
        val podium = savePodium()
        val single = saveContestWithOneWinner("single", ContestStatusType.WINNER_SELECTED, authorIndex = 4)
        saveContest("no-winner", ContestStatusType.WINNER_SELECTED)

        requestWinners()
            .statusCode(200)
            .body("data.contests.size()", equalTo(2))
            .body("data.contests.contestId", containsInAnyOrder(podium.contestId, single.id!!.toInt()))
    }

    @Test
    @DisplayName(
        "수상작 목록 조회 - 현재 동작(지금 API 쓰기 경로로는 생기지 않는 상태): " +
            "저장 상태가 ACTIVE인 콘테스트는 수상자가 있어도 빠진다"
    )
    fun `getContestsWithWinners - 현재 동작 - 지금 API 쓰기 경로로는 생기지 않는 상태 - 저장 상태가 ACTIVE면 수상자가 있어도 빠진다`() {
        val selected = saveContestWithOneWinner("selected", ContestStatusType.WINNER_SELECTED, authorIndex = 1)
        saveContestWithOneWinner("unselected", ContestStatusType.ACTIVE, authorIndex = 2)

        requestWinners()
            .statusCode(200)
            .body("data.contests.contestId", contains(selected.id!!.toInt()))
    }

    @Test
    @DisplayName("수상작 목록·상세 조회 - 이미지 없는 수상 피드의 feedImageUrl은 목록과 상세 모두 콘테스트 썸네일이다")
    fun `getContestsWithWinners·getContestWinnerDetail - 이미지 없는 수상 피드는 목록과 상세 모두 콘테스트 썸네일이다`() {
        val contest = saveContestWithOneWinner("no-image", ContestStatusType.WINNER_SELECTED, authorIndex = 1)

        requestWinners()
            .statusCode(200)
            .body("data.contests[0].winners[0].feedImageUrl", equalTo(contest.thumbnailUrl))
        requestWinnerDetail(contest.id!!.toInt())
            .statusCode(200)
            .body("data.winners[0].feedImageUrl", equalTo(contest.thumbnailUrl))
    }

    @Test
    @DisplayName(
        "수상작 목록·상세 조회 - 이미지 있는 수상 피드는 첫 이미지, 이미지 없는 수상 피드는 콘테스트 썸네일이고 " +
            "상세의 feedImageUrl은 목록과 같다"
    )
    fun `getContestsWithWinners·getContestWinnerDetail - 이미지 유무가 섞인 수상작의 feedImageUrl은 목록과 상세가 같다`() {
        val contest = saveContest("mixed", ContestStatusType.WINNER_SELECTED)
        val withImages = enterWithTwoImages(contest, rank = 1)
        val author = saveMember(2)
        saveWinner(withImages.participation, rank = 1)
        saveWinner(saveParticipation(author, contest, saveFeed(author, "이미지 없는 2위 피드")), rank = 2)
        val expected = arrayOf(withImages.imageUrls.first(), contest.thumbnailUrl)

        requestWinners()
            .statusCode(200)
            .body("data.contests[0].winners.feedImageUrl", contains(*expected))
        requestWinnerDetail(contest.id!!.toInt())
            .statusCode(200)
            .body("data.winners.feedImageUrl", contains(*expected))
    }

    @Test
    @DisplayName(
        "수상작 목록·상세 조회 - 현재 동작(지금 API 쓰기 경로로는 생기지 않는 상태): 썸네일이 빈 문자열인 콘테스트" +
            "(V18 마이그레이션 전에 만든 행)의 이미지 없는 수상 피드는 목록과 상세 모두 feedImageUrl이 빈 문자열이다"
    )
    fun `getContestsWithWinners·getContestWinnerDetail - 현재 동작 - 지금 API 쓰기 경로로는 생기지 않는 상태 - 빈 썸네일이면 빈 문자열`() {
        val contest = saveContestWithOneWinner("legacy", ContestStatusType.WINNER_SELECTED, authorIndex = 1)
        jdbcTemplate.update("UPDATE contest SET thumbnail_url = '' WHERE id = ?", contest.id)

        requestWinners()
            .statusCode(200)
            .body("data.contests[0].winners[0].feedImageUrl", equalTo(""))
        requestWinnerDetail(contest.id!!.toInt())
            .statusCode(200)
            .body("data.winners[0].feedImageUrl", equalTo(""))
    }

    @Test
    @DisplayName(
        "내 수상 콘테스트 목록 조회 - 현재 동작: 이미지 없는 수상 피드의 feedImageUrl은 수상작 목록·상세의 " +
            "콘테스트 썸네일과 달리 null이고, thumbnailUrl은 콘테스트 썸네일이다"
    )
    fun `getMyAwardContests - 현재 동작 - 이미지 없는 수상 피드의 feedImageUrl은 목록·상세의 썸네일과 달리 null이다`() {
        val contest = saveContest("my-award", ContestStatusType.WINNER_SELECTED)
        val author = saveMember(1)
        saveWinner(saveParticipation(author, contest, saveFeed(author, "이미지 없는 수상 피드")), rank = 1)

        requestWinners()
            .statusCode(200)
            .body("data.contests[0].winners[0].feedImageUrl", equalTo(contest.thumbnailUrl))
        requestWinnerDetail(contest.id!!.toInt())
            .statusCode(200)
            .body("data.winners[0].feedImageUrl", equalTo(contest.thumbnailUrl))
        requestMyAwards(author)
            .statusCode(200)
            .body("data.content[0].thumbnailUrl", equalTo(contest.thumbnailUrl))
            .body("data.content[0]", hasKey("feedImageUrl"))
            .body("data.content[0].feedImageUrl", nullValue())
    }

    private fun requestWinners(): ValidatableResponse {
        return RestAssured.given()
            .`when`()
            .get("/api/v1/contests/winners")
            .then()
    }

    private fun requestWinnerDetail(contestId: Int): ValidatableResponse {
        return RestAssured.given()
            .`when`()
            .get("/api/v1/contests/{contestId}/winners", contestId)
            .then()
    }

    private fun requestMyAwards(member: MemberJpaEntity): ValidatableResponse {
        return RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .get("/api/v1/contests/my-awards")
            .then()
    }

    private fun savePodium(): Podium {
        val contest = saveContest("podium", ContestStatusType.WINNER_SELECTED)
        val outsider = saveMember(0)
        repeat(2) { saveFeed(outsider, "콘테스트에 참여하지 않은 피드 $it") }
        val (first, second, third) = (1..3).map { rank -> enterWithTwoImages(contest, rank) }
        val winnersInSaveOrder = listOf(third, second, first).map { saveWinner(it.participation, it.rank) }
        val entriesByRank = listOf(first, second, third)
        return Podium(
            contestId = contest.id!!.toInt(),
            winnerIds = winnersInSaveOrder.reversed().map { it.id!!.toInt() },
            feedIds = entriesByRank.map { it.participation.feed.id!!.toInt() },
            firstImageUrls = entriesByRank.map { it.imageUrls.first() }
        )
    }

    private fun enterWithTwoImages(contest: ContestJpaEntity, rank: Int): Entry {
        val author = saveMember(rank)
        val feed = saveFeed(author, "${rank}위 피드")
        val imageUrls = createAndSaveFeedImages(feed, "rank$rank-first.jpg", "rank$rank-second.jpg")
        return Entry(rank, saveParticipation(author, contest, feed), imageUrls)
    }

    private fun saveContestWithOneWinner(slug: String, status: ContestStatusType, authorIndex: Int): ContestJpaEntity {
        val contest = saveContest(slug, status)
        val author = saveMember(authorIndex)
        val participation = saveParticipation(author, contest, saveFeed(author, "$slug 수상 피드"))
        saveWinner(participation, rank = 1)
        return contest
    }

    private fun saveMember(index: Int): MemberJpaEntity = createAndSaveMember(
        memberId = "member$index",
        nickname = "회원$index",
        email = "member$index@example.com",
        socialId = "member-social-$index"
    )

    private fun saveContest(slug: String, status: ContestStatusType): ContestJpaEntity {
        return contestJpaRepository.save(
            ContestJpaEntity(
                title = "$slug 콘테스트",
                startedAt = BASE_TIME.minusDays(30),
                expiredAt = BASE_TIME.minusDays(10),
                status = status,
                thumbnailUrl = "https://example.com/contests/$slug.jpg"
            )
        )
    }

    private fun saveFeed(author: MemberJpaEntity, title: String): FeedJpaEntity {
        return feedJpaRepository.save(
            FeedJpaEntity(title = title, content = "내용", board = createAndSaveBoard(), member = author)
        )
    }

    private fun saveParticipation(
        author: MemberJpaEntity,
        contest: ContestJpaEntity,
        feed: FeedJpaEntity
    ): ContestParticipationJpaEntity {
        return contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = author, contest = contest, feed = feed)
        )
    }

    private fun saveWinner(participation: ContestParticipationJpaEntity, rank: Int): ContestWinnerJpaEntity {
        return contestWinnerJpaRepository.save(
            ContestWinnerJpaEntity(
                winnerRank = rank,
                description = "${rank}위 설명",
                contest = participation.contest,
                participation = participation
            )
        )
    }

    private data class Entry(
        val rank: Int,
        val participation: ContestParticipationJpaEntity,
        val imageUrls: List<String>
    )

    private data class Podium(
        val contestId: Int,
        val winnerIds: List<Int>,
        val feedIds: List<Int>,
        val firstImageUrls: List<String>
    )

    private companion object {
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
    }
}
