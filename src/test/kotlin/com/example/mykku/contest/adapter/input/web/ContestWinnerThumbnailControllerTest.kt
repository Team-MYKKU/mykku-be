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
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

private typealias ImageRow = Pair<Long, String>

@DisplayName("수상작 목록·상세·내 수상의 대표 이미지(피드 안 최소 id 이미지)와 대체값 통합 테스트")
class ContestWinnerThumbnailControllerTest : BaseControllerTest() {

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
        "수상작 목록 조회 - 여러 장인 수상 피드는 저장 순서와 상관없이 그 피드의 최소 id 이미지이고, " +
            "작성자가 탈퇴한 수상 피드도 같으며, 이미지 없는 수상 피드는 콘테스트 썸네일이다"
    )
    fun `getContestsWithWinners - 피드 안 최소 id 이미지이고 이미지가 없으면 콘테스트 썸네일이다`() {
        val awards = saveAwards()

        RestAssured.given()
            .`when`()
            .get("/api/v1/contests/winners")
            .then()
            .statusCode(200)
            .body(winnerImagesOf(awards.podium), contains(imageUrl("a-min.jpg"), imageUrl("b-min.jpg")))
            .body(winnerImagesOf(awards.imageless), contains(awards.imageless.thumbnailUrl))
    }

    @Test
    @DisplayName(
        "수상작 상세 조회 - 여러 장인 수상 피드는 그 피드의 최소 id 이미지이고 탈퇴 작성자는 닉네임이 빈 문자열이며, " +
            "이미지 없는 수상 피드는 콘테스트 썸네일이다"
    )
    fun `getContestWinnerDetail - 피드 안 최소 id 이미지이고 이미지가 없으면 콘테스트 썸네일이다`() {
        val awards = saveAwards()

        requestWinnerDetail(awards.podium)
            .body("data.winners.feedImageUrl", contains(imageUrl("a-min.jpg"), imageUrl("b-min.jpg")))
            .body("data.winners.authorNickname", contains(awards.author.nickname, ""))
        requestWinnerDetail(awards.imageless)
            .body("data.winners.feedImageUrl", contains(awards.imageless.thumbnailUrl))
    }

    @Test
    @DisplayName(
        "내 수상 콘테스트 목록 조회 - 여러 장인 수상 피드는 그 피드의 최소 id 이미지, 이미지 없는 수상 피드는 콘테스트 썸네일이고 " +
            "미리보기는 피드 이미지가 아니라 콘테스트 썸네일만 준다"
    )
    fun `getMyAwardContests - 피드 안 최소 id 이미지이고 미리보기는 콘테스트 썸네일이다`() {
        val awards = saveAwards()

        requestAsAuthor(awards, "/api/v1/contests/my-awards")
            .body(myAwardImageOf(awards.imagesFeedId), equalTo(imageUrl("a-min.jpg")))
            .body(myAwardImageOf(awards.imagelessFeedId), equalTo(awards.imageless.thumbnailUrl))
        requestAsAuthor(awards, "/api/v1/contests/my-awards/preview")
            .body("data.thumbnailUrl", containsInAnyOrder(awards.podium.thumbnailUrl, awards.imageless.thumbnailUrl))
    }

    private fun saveAwards(): Awards {
        saveFeedWithImages(saveMember("decoy"), "수상하지 않은 피드", DECOY_IMAGES)
        val author = saveMember("author")
        val withdrawn = saveMember("withdrawn")
        val podium = saveContest("podium")
        val imagesFeed = saveFeedWithImages(author, "이미지 세 장", AUTHOR_IMAGES)
        saveWinner(podium, saveFeedWithImages(withdrawn, "탈퇴 작성자", WITHDRAWN_IMAGES), rank = 2)
        saveWinner(podium, imagesFeed, rank = 1)
        val imageless = saveContest("imageless")
        val imagelessFeed = saveFeedWithImages(author, "이미지 없음", emptyList())
        saveWinner(imageless, imagelessFeed, rank = 1)
        withdraw(withdrawn)
        return Awards(podium, imageless, author, imagesFeed.id!!.toInt(), imagelessFeed.id!!.toInt())
    }

    private fun saveFeedWithImages(author: MemberJpaEntity, title: String, images: List<ImageRow>): FeedJpaEntity {
        val feed = FeedJpaEntity(title = title, content = "내용", board = createAndSaveBoard(), member = author)
        val saved = feedJpaRepository.save(feed)
        images.forEach { (id, name) -> insertImage(saved, id, name) }
        return saved
    }

    private fun insertImage(feed: FeedJpaEntity, id: Long, name: String) {
        jdbcTemplate.update(INSERT_IMAGE, id, imageUrl(name), feed.id, BASE_TIME, BASE_TIME)
    }

    private fun saveWinner(contest: ContestJpaEntity, feed: FeedJpaEntity, rank: Int): ContestWinnerJpaEntity {
        val participation = contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = feed.member, contest = contest, feed = feed)
        )
        val winner = ContestWinnerJpaEntity(
            winnerRank = rank,
            description = "${rank}위",
            contest = contest,
            participation = participation
        )
        return contestWinnerJpaRepository.save(winner)
    }

    private fun saveContest(slug: String): ContestJpaEntity = contestJpaRepository.save(
        ContestJpaEntity(
            title = "$slug 콘테스트",
            startedAt = BASE_TIME.minusDays(30),
            expiredAt = BASE_TIME.minusDays(10),
            status = ContestStatusType.WINNER_SELECTED,
            thumbnailUrl = "https://example.com/contests/$slug.jpg"
        )
    )

    private fun saveMember(name: String): MemberJpaEntity = createAndSaveMember(
        memberId = name,
        nickname = name,
        email = "$name@example.com",
        socialId = "social-$name"
    )

    private fun requestWinnerDetail(contest: ContestJpaEntity): ValidatableResponse = RestAssured.given()
        .`when`()
        .get("/api/v1/contests/{contestId}/winners", contest.id)
        .then()
        .statusCode(200)

    private fun requestAsAuthor(awards: Awards, path: String): ValidatableResponse = RestAssured.given()
        .headers(createAuthHeaders(awards.author.id))
        .`when`()
        .get(path)
        .then()
        .statusCode(200)

    private fun winnerImagesOf(contest: ContestJpaEntity): String =
        "data.contests.find { it.contestId == ${contest.id} }.winners.feedImageUrl"

    private fun myAwardImageOf(feedId: Int): String = "data.content.find { it.feedId == $feedId }.feedImageUrl"

    private fun imageUrl(name: String): String = "https://test-bucket.s3.amazonaws.com/feed-images/$name"

    private data class Awards(
        val podium: ContestJpaEntity,
        val imageless: ContestJpaEntity,
        val author: MemberJpaEntity,
        val imagesFeedId: Int,
        val imagelessFeedId: Int
    )

    private companion object {
        const val INSERT_IMAGE = "INSERT INTO feed_image (id, url, width, height, feed_id, created_at, updated_at) " +
            "VALUES (?, ?, 10, 10, ?, ?, ?)"
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        val DECOY_IMAGES: List<ImageRow> = listOf(5L to "decoy.jpg")
        val AUTHOR_IMAGES: List<ImageRow> = listOf(120L to "a-mid.jpg", 150L to "a-max.jpg", 90L to "a-min.jpg")
        val WITHDRAWN_IMAGES: List<ImageRow> = listOf(70L to "b-max.jpg", 60L to "b-min.jpg")
    }
}
