package com.example.mykku.board.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeFeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("게시판 인기 피드 조회 통합 테스트")
class PopularFeedControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var likeFeedJpaRepository: LikeFeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var board: BoardJpaEntity
    private lateinit var author: MemberJpaEntity
    private lateinit var likers: List<MemberJpaEntity>

    @BeforeEach
    fun setUp() {
        board = createAndSaveBoard()
        author = createAndSaveMember()
        likers = (1..3).map {
            createAndSaveMember("popliker$it", email = "popliker$it@example.com", socialId = "popliker$it")
        }
    }

    @Test
    @DisplayName("인기 피드 조회 - 7일 12시간 전 피드는 좋아요가 가장 많아도 빠지고 6일 12시간 전 피드만 나온다")
    fun `getPopularFeedsByBoard - 7일보다 오래된 피드는 좋아요가 가장 많아도 빠진다`() {
        saveFeedAt("7일 12시간 전 피드", daysAgo = 7, likes = 3, extraHours = 12)
        val recent = saveFeedAt("6일 12시간 전 피드", daysAgo = 6, likes = 1, extraHours = 12)

        requestPopularFeeds(emptyMap())
            .statusCode(200)
            .body("message", equalTo("인기 피드 목록을 성공적으로 조회했습니다."))
            .body("data.feeds.id", contains(recent.id!!.toInt()))
            .body("data.feeds.rank", contains(1))
    }

    @Test
    @DisplayName("인기 피드 조회 - 7일 안 피드가 4개면 좋아요 수 내림차순으로 3개만 rank 1~3으로 나온다")
    fun `getPopularFeedsByBoard - 7일 안 피드가 4개 이상이면 좋아요 많은 순으로 3개만 돌려준다`() {
        val expected = saveFourRecentFeeds()

        requestPopularFeeds(emptyMap())
            .statusCode(200)
            .body("data.feeds.id", contains(*idsOf(expected)))
            .body("data.feeds.rank", contains(1, 2, 3))
            .body("data.feeds.title", contains("좋아요 셋", "좋아요 둘", "좋아요 하나"))
            .body("data.feeds.content", contains("좋아요 셋 내용", "좋아요 둘 내용", "좋아요 하나 내용"))
    }

    @Test
    @DisplayName("인기 피드 조회 - 차단 관계와 차단 키워드가 없는 회원도 비로그인과 같은 3개를 받는다")
    fun `getPopularFeedsByBoard - 차단이 없는 회원도 좋아요 많은 순으로 3개만 받는다`() {
        val expected = saveFourRecentFeeds()
        val viewer = createAndSaveMember("popviewer", email = "popviewer@example.com", socialId = "popviewer")

        requestPopularFeeds(createAuthHeaders(viewer.id))
            .statusCode(200)
            .body("data.feeds.id", contains(*idsOf(expected)))
            .body("data.feeds.rank", contains(1, 2, 3))
    }

    @Test
    @DisplayName("인기 피드 조회 - 좋아요 수가 같으면 created_at이 늦은 피드가 먼저다")
    fun `getPopularFeedsByBoard - 좋아요 수가 같으면 최근에 작성된 피드가 먼저다`() {
        val fourDaysAgo = saveFeedAt("나흘 전 동률", daysAgo = 4, likes = 1)
        val twoDaysAgo = saveFeedAt("이틀 전 동률", daysAgo = 2, likes = 1)
        val sixDaysAgo = saveFeedAt("엿새 전 동률", daysAgo = 6, likes = 1)

        requestPopularFeeds(emptyMap())
            .statusCode(200)
            .body("data.feeds.id", contains(*idsOf(listOf(twoDaysAgo, fourDaysAgo, sixDaysAgo))))
            .body("data.feeds.rank", contains(1, 2, 3))
    }

    @Test
    @DisplayName("인기 피드 조회 - 좋아요가 0인 피드도 3개 안이면 나온다")
    fun `getPopularFeedsByBoard - 좋아요가 0인 피드도 3개 안에 들 수 있다`() {
        val liked = saveFeedAt("좋아요 둘", daysAgo = 5, likes = 2)
        val unliked = saveFeedAt("좋아요 없음", daysAgo = 3, likes = 0)

        requestPopularFeeds(emptyMap())
            .statusCode(200)
            .body("data.feeds.id", contains(liked.id!!.toInt(), unliked.id!!.toInt()))
            .body("data.feeds.rank", contains(1, 2))
    }

    @Test
    @DisplayName("인기 피드 조회 - 다른 게시판 피드는 좋아요가 더 많고 더 최근이어도 빠진다")
    fun `getPopularFeedsByBoard - 다른 게시판의 피드는 나오지 않는다`() {
        saveFeedAt("다른 게시판 피드", daysAgo = 1, likes = 3, target = createAndSaveBoard("다른 게시판"))
        val sameBoard = saveFeedAt("같은 게시판 피드", daysAgo = 2, likes = 1)

        requestPopularFeeds(emptyMap())
            .statusCode(200)
            .body("data.feeds.id", contains(sameBoard.id!!.toInt()))
            .body("data.feeds.rank", contains(1))
    }

    private fun saveFourRecentFeeds(): List<FeedJpaEntity> {
        val oneLike = saveFeedAt("좋아요 하나", daysAgo = 2, likes = 1)
        val threeLikes = saveFeedAt("좋아요 셋", daysAgo = 5, likes = 3)
        saveFeedAt("좋아요 없음", daysAgo = 1, likes = 0)
        val twoLikes = saveFeedAt("좋아요 둘", daysAgo = 4, likes = 2)
        return listOf(threeLikes, twoLikes, oneLike)
    }

    private fun saveFeedAt(
        title: String,
        daysAgo: Long,
        likes: Int,
        extraHours: Long = 0,
        target: BoardJpaEntity = board
    ): FeedJpaEntity {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = title, content = "$title 내용", board = target, member = author)
        )
        jdbcTemplate.update(UPDATE_CREATED_AT, LocalDateTime.now().minusDays(daysAgo).minusHours(extraHours), feed.id)
        likers.take(likes).forEach { likeFeedJpaRepository.save(LikeFeedJpaEntity(member = it, feed = feed)) }
        return feed
    }

    private fun requestPopularFeeds(headers: Map<String, String>): ValidatableResponse =
        RestAssured.given()
            .headers(headers)
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds/popular", board.id)
            .then()

    private fun idsOf(feeds: List<FeedJpaEntity>): Array<Int> = feeds.map { it.id!!.toInt() }.toTypedArray()

    private companion object {
        const val UPDATE_CREATED_AT = "UPDATE feed SET created_at = ? WHERE id = ?"
    }
}
