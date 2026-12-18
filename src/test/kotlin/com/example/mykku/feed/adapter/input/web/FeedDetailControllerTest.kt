package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestTagJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestTagJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.feed.adapter.output.persistence.entity.FeedImageJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedTagJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedImageJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedTagJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeFeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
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

@DisplayName("피드 상세 조회 통합 테스트")
class FeedDetailControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedImageJpaRepository: FeedImageJpaRepository

    @Autowired
    private lateinit var feedTagJpaRepository: FeedTagJpaRepository

    @Autowired
    private lateinit var likeFeedJpaRepository: LikeFeedJpaRepository

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestTagJpaRepository: ContestTagJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("피드 상세 조회 - 작성자는 문자열 memberId·닉네임·프로필 이미지와 대표 칭호 id·name·description으로 나온다")
    fun `getFeedDetail - 작성자의 문자열 memberId와 대표 칭호를 돌려준다`() {
        val scenario = saveScenario()

        requestDetail(scenario.feed, createAuthHeaders(scenario.liker.id))
            .statusCode(200)
            .body("data.author.memberId", equalTo(AUTHOR_MEMBER_ID))
            .body("data.author.nickname", equalTo(AUTHOR_NICKNAME))
            .body("data.author.profileImage", equalTo(AUTHOR_PROFILE_IMAGE))
            .body("data.author.role.id", equalTo(scenario.role.id!!.toInt()))
            .body("data.author.role.name", equalTo(ROLE_NAME))
            .body("data.author.role.description", equalTo(ROLE_DESCRIPTION))
    }

    @Test
    @DisplayName("피드 상세 조회 - id는 피드 id, boardId는 그 피드가 속한 게시판 id다(피드 id와 게시판 id가 다른 데이터)")
    fun `getFeedDetail - id와 boardId를 피드 id와 게시판 id로 돌려준다`() {
        val scenario = saveScenario()
        val boardId = scenario.feed.board.id!!
        assertThat(scenario.feed.id).isNotEqualTo(boardId)

        requestDetail(scenario.feed, createAuthHeaders(scenario.liker.id))
            .statusCode(200)
            .body("data.id", equalTo(scenario.feed.id!!.toInt()))
            .body("data.boardId", equalTo(boardId.toInt()))
    }

    @Test
    @DisplayName("피드 상세 조회 - 이미지는 삽입 순서(id 오름차순)로 id·url·width·height가 나온다")
    fun `getFeedDetail - 이미지를 id 오름차순으로 돌려준다`() {
        val scenario = saveScenario()
        val images = scenario.images

        requestDetail(scenario.feed, createAuthHeaders(scenario.liker.id))
            .statusCode(200)
            .body("data.images.id", contains(*images.map { it.id!!.toInt() }.toTypedArray()))
            .body("data.images.url", contains(*images.map { it.url }.toTypedArray()))
            .body("data.images.width", contains(1080, 800, 1200))
            .body("data.images.height", contains(1350, 600, 900))
    }

    @Test
    @DisplayName("피드 상세 조회 - 마감된 콘테스트라도 제목이 같은 contest_tag가 있으면 isContest=true, 대소문자만 다르면 false다")
    fun `getFeedDetail - 제목이 정확히 같은 콘테스트 태그만 isContest가 true다`() {
        val scenario = saveScenario()

        requestDetail(scenario.feed, createAuthHeaders(scenario.liker.id))
            .statusCode(200)
            .body("data.tags.title", containsInAnyOrder(CONTEST_TAG, NORMAL_TAG, CASE_VARIANT_FEED_TAG))
            .body(isContestPath(CONTEST_TAG), equalTo(true))
            .body(isContestPath(NORMAL_TAG), equalTo(false))
            .body(isContestPath(CASE_VARIANT_FEED_TAG), equalTo(false))
    }

    @Test
    @DisplayName("피드 상세 조회 - likeCount는 feed.like_count 컬럼이 아니라 이 피드의 like_feed 행 수이고 좋아요한 회원은 isLiked=true다")
    fun `getFeedDetail - likeCount는 like_feed 행 수이고 좋아요한 회원은 isLiked가 true다`() {
        val scenario = saveScenario()
        assertThat(likeCountColumn(scenario.feed)).isEqualTo(STALE_LIKE_COUNT)
        assertThat(likeFeedJpaRepository.countByFeedId(scenario.feed.id!!)).isEqualTo(1L)
        assertThat(likeFeedJpaRepository.count()).isEqualTo(3L)

        requestDetail(scenario.feed, createAuthHeaders(scenario.liker.id))
            .statusCode(200)
            .body("data.likeCount", equalTo(1))
            .body("data.isLiked", equalTo(true))
    }

    @Test
    @DisplayName("피드 상세 조회 - 다른 피드에만 좋아요한 작성자 토큰이면 isLiked=false이고 likeCount=1이다")
    fun `getFeedDetail - 다른 피드에만 좋아요한 작성자가 조회하면 isLiked가 false다`() {
        val scenario = saveScenario()

        requestDetail(scenario.feed, createAuthHeaders(scenario.author.id))
            .statusCode(200)
            .body("data.likeCount", equalTo(1))
            .body("data.isLiked", equalTo(false))
    }

    @Test
    @DisplayName("피드 상세 조회 - 비로그인이면 isLiked=false이고 likeCount=1이다")
    fun `getFeedDetail - 비로그인으로 조회하면 isLiked가 false다`() {
        val scenario = saveScenario()

        requestDetail(scenario.feed, emptyMap())
            .statusCode(200)
            .body("data.likeCount", equalTo(1))
            .body("data.isLiked", equalTo(false))
    }

    @Test
    @DisplayName("피드 상세 조회 - 탈퇴 작성자(member_id NULL) 피드는 author 키가 빠지지 않고 값이 null이다")
    fun `getFeedDetail - 탈퇴 작성자 피드는 author가 null로 나온다`() {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "탈퇴 작성자 피드", content = "탈퇴 작성자 본문", board = createAndSaveBoard(), member = null)
        )

        requestDetail(feed, emptyMap())
            .statusCode(200)
            .body("data.id", equalTo(feed.id!!.toInt()))
            .body("data", hasKey("author"))
            .body("data.author", nullValue())
    }

    @Test
    @DisplayName("피드 상세 조회 - 피드 ID가 0이면 FeedId 검증 없이 조회해 404 FD001이다")
    fun `getFeedDetail - 피드 ID 0은 404 FD001이다`() {
        RestAssured.given()
            .`when`()
            .get("/api/v1/feeds/{feedId}", 0)
            .then()
            .statusCode(404)
            .body("code", equalTo(FeedErrorCode.FEED_NOT_FOUND.code))
            .body("message", equalTo(FeedErrorCode.FEED_NOT_FOUND.message))
    }

    private fun saveScenario(): Scenario {
        val liker = createAndSaveMember("detailliker", email = "detailliker@example.com", socialId = "detailliker")
        val third = createAndSaveMember("detailthird", email = "detailthird@example.com", socialId = "detailthird")
        val role = roleJpaRepository.save(RoleJpaEntity(name = ROLE_NAME, description = ROLE_DESCRIPTION))
        val author = createAndSaveMember(
            AUTHOR_MEMBER_ID, AUTHOR_NICKNAME, role = role, profileImage = AUTHOR_PROFILE_IMAGE
        )
        val board = saveBoardWithOtherFeedLikedBy(author, third)
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "상세 피드", content = "상세 피드 본문", board = board, member = author)
        )
        val images = saveImages(feed)
        saveTags(feed)
        likeFeedJpaRepository.save(LikeFeedJpaEntity(member = liker, feed = feed))
        jdbcTemplate.update("UPDATE feed SET like_count = ? WHERE id = ?", STALE_LIKE_COUNT, feed.id)
        return Scenario(role, author, liker, feed, images)
    }

    private fun saveBoardWithOtherFeedLikedBy(author: MemberJpaEntity, third: MemberJpaEntity): BoardJpaEntity {
        val board = createAndSaveBoard()
        val otherFeed = feedJpaRepository.save(
            FeedJpaEntity(title = "같은 게시판 다른 피드", content = "다른 피드 본문", board = board, member = third)
        )
        listOf(author, third).forEach { likeFeedJpaRepository.save(LikeFeedJpaEntity(member = it, feed = otherFeed)) }
        return board
    }

    private fun saveImages(feed: FeedJpaEntity): List<FeedImageJpaEntity> = listOf(
        saveImage(feed, "b-first.jpg", 1080, 1350),
        saveImage(feed, "c-second.jpg", 800, 600),
        saveImage(feed, "a-third.jpg", 1200, 900)
    )

    private fun saveTags(feed: FeedJpaEntity) {
        saveExpiredContestTags(CONTEST_TAG, CASE_VARIANT_CONTEST_TAG)
        listOf(CONTEST_TAG, NORMAL_TAG, CASE_VARIANT_FEED_TAG).forEach { saveTag(feed, it) }
    }

    private fun saveImage(feed: FeedJpaEntity, name: String, width: Int, height: Int): FeedImageJpaEntity =
        feedImageJpaRepository.save(
            FeedImageJpaEntity(url = "https://cdn.example.com/feed/$name", width = width, height = height, feed = feed)
        )

    private fun saveTag(feed: FeedJpaEntity, title: String): FeedTagJpaEntity =
        feedTagJpaRepository.save(FeedTagJpaEntity(feed = feed, title = title))

    private fun saveExpiredContestTags(vararg titles: String) {
        val contest = contestJpaRepository.save(
            ContestJpaEntity(
                title = "마감된 콘테스트",
                startedAt = LocalDateTime.now().minusDays(20),
                expiredAt = LocalDateTime.now().minusDays(10),
                status = ContestStatusType.EXPIRED,
                thumbnailUrl = "https://cdn.example.com/contest.jpg"
            )
        )
        titles.forEach { contestTagJpaRepository.save(ContestTagJpaEntity(title = it, contest = contest)) }
    }

    private fun likeCountColumn(feed: FeedJpaEntity): Int? =
        jdbcTemplate.queryForObject("SELECT like_count FROM feed WHERE id = ?", Int::class.java, feed.id)

    private fun isContestPath(title: String): String = "data.tags.find { it.title == '$title' }.isContest"

    private fun requestDetail(feed: FeedJpaEntity, headers: Map<String, String>): ValidatableResponse =
        RestAssured.given()
            .headers(headers)
            .`when`()
            .get("/api/v1/feeds/{feedId}", feed.id)
            .then()

    private data class Scenario(
        val role: RoleJpaEntity,
        val author: MemberJpaEntity,
        val liker: MemberJpaEntity,
        val feed: FeedJpaEntity,
        val images: List<FeedImageJpaEntity>
    )

    private companion object {
        const val AUTHOR_MEMBER_ID = "detailauthor"
        const val AUTHOR_NICKNAME = "상세작성자"
        const val AUTHOR_PROFILE_IMAGE = "https://cdn.example.com/profile/author.png"
        const val ROLE_NAME = "상세 칭호"
        const val ROLE_DESCRIPTION = "상세 조회 칭호 설명"
        const val CONTEST_TAG = "공모태그"
        const val NORMAL_TAG = "일상"
        const val CASE_VARIANT_CONTEST_TAG = "MykkuCup"
        const val CASE_VARIANT_FEED_TAG = "mykkucup"
        const val STALE_LIKE_COUNT = 99
    }
}
