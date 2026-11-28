package com.example.mykku.member.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.adapter.output.persistence.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.everyItem
import org.hamcrest.Matchers.notNullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("MemberFeedController 통합 테스트")
class MemberFeedControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("내가 쓴 피드 목록 조회 - 정상 케이스")
    fun `getMyFeeds - 내가 쓴 피드 목록을 조회한다`() {
        val member = createAndSaveMember()
        val board = createAndSaveBoard()
        val feeds = listOf(saveFeed(member, board, "피드1", "내용1"), saveFeed(member, board, "피드2", "내용2"))
        spreadCreatedAt(feeds, listOf(1L, 2L))

        requestMyFeeds(member.id, page = 0, size = 20)
            .statusCode(200)
            .body("message", equalTo("내 피드 목록을 성공적으로 조회했습니다."))
            .body("data", notNullValue())
            .body("data.totalElements", equalTo(2))
            .body("data.feeds.id", contains(*idsOf(feeds.reversed())))
            .body("data.feeds.title", contains("피드2", "피드1"))
            .body("data.feeds.content", contains("내용2", "내용1"))
    }

    @Test
    @DisplayName("내가 쓴 피드 목록 조회 - 작성한 피드가 없는 경우")
    fun `getMyFeeds - 작성한 피드가 없으면 빈 목록을 반환한다`() {
        // given
        val member = createAndSaveMember()
        val authHeader = getBearerToken(member.id)

        // when & then
        RestAssured.given()
            .header("Authorization", authHeader)
            .queryParam("page", 0)
            .queryParam("size", 20)
        .`when`()
            .get("/api/v1/members/me/feeds")
        .then()
            .statusCode(200)
            .body("message", equalTo("내 피드 목록을 성공적으로 조회했습니다."))
            .body("data", notNullValue())
            .body("data.totalElements", equalTo(0))
    }

    @Test
    @DisplayName("내가 쓴 피드 목록 조회 - 페이지네이션 동작 확인")
    fun `getMyFeeds - 페이지네이션이 정상 동작한다`() {
        // given
        val member = createAndSaveMember()
        val board = createAndSaveBoard()
        val authHeader = getBearerToken(member.id)

        repeat(5) { index ->
            feedJpaRepository.save(
                FeedJpaEntity(title = "피드${index + 1}", content = "내용", board = board, member = member)
            )
        }

        // when & then
        RestAssured.given()
            .header("Authorization", authHeader)
            .queryParam("page", 0)
            .queryParam("size", 2)
        .`when`()
            .get("/api/v1/members/me/feeds")
        .then()
            .statusCode(200)
            .body("data.totalElements", equalTo(5))
            .body("data.totalPages", equalTo(3))
            .body("data.size", equalTo(2))
    }

    @Test
    @DisplayName("내가 쓴 피드 목록 조회 - 인증 없이 접근 시 401 에러")
    fun `getMyFeeds - 인증 없이 접근하면 401 에러가 발생한다`() {
        // when & then
        RestAssured.given()
            .queryParam("page", 0)
            .queryParam("size", 20)
        .`when`()
            .get("/api/v1/members/me/feeds")
        .then()
            .statusCode(401)
    }

    @Test
    @DisplayName("내가 쓴 피드 목록 조회 - 같은 게시판의 다른 회원 피드는 목록과 totalElements에 들어가지 않는다")
    fun `getMyFeeds - 다른 회원의 피드는 빼고 내가 쓴 피드만 반환한다`() {
        val member = createAndSaveMember()
        val other = createOtherMember()
        val board = createAndSaveBoard()
        val myFeeds = listOf("내 피드1", "내 피드2").map { saveFeed(member, board, it) }
        listOf("다른 회원 피드1", "다른 회원 피드2").forEach { saveFeed(other, board, it) }

        requestMyFeeds(member.id, page = 0, size = 20)
            .statusCode(200)
            .body("data.totalElements", equalTo(2))
            .body("data.feeds.id", containsInAnyOrder(*idsOf(myFeeds)))
            .body("data.feeds.author.memberId", everyItem(equalTo(member.memberId)))
    }

    @Test
    @DisplayName("내가 쓴 피드 목록 조회 - 피드 id 순서가 아니라 피드 생성 시각 최신순으로 페이지를 나눈다")
    fun `getMyFeeds - 피드 createdAt 최신순으로 size 2씩 page 0·1·2를 나눈다`() {
        val member = createAndSaveMember()
        val board = createAndSaveBoard()
        val feeds = (1..5).map { saveFeed(member, board, "피드$it") }
        spreadCreatedAt(feeds, listOf(3L, 1L, 5L, 2L, 4L))

        assertFeedPage(member.id, page = 0, expected = listOf(feeds[2], feeds[4]), hasNext = true)
        assertFeedPage(member.id, page = 1, expected = listOf(feeds[0], feeds[3]), hasNext = true)
        assertFeedPage(member.id, page = 2, expected = listOf(feeds[1]), hasNext = false)
    }

    @Test
    @DisplayName("내가 쓴 피드 목록 조회 - page가 음수면 400 C103")
    fun `getMyFeeds - page가 음수면 400 C103을 반환한다`() {
        val member = createAndSaveMember()

        requestMyFeeds(member.id, page = -1, size = 20)
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_PAGE_NUMBER.code))
    }

    @ParameterizedTest(name = "내가 쓴 피드 목록 조회 - size={0}이면 400 C104")
    @ValueSource(ints = [0, 1001])
    @DisplayName("내가 쓴 피드 목록 조회 - size가 1 미만이거나 1000을 넘으면 400 C104")
    fun `getMyFeeds - size가 1 미만이거나 1000을 넘으면 400 C104를 반환한다`(size: Int) {
        val member = createAndSaveMember()

        requestMyFeeds(member.id, page = 0, size = size)
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_PAGE_SIZE.code))
    }

    private fun createOtherMember(): MemberJpaEntity {
        return createAndSaveMember(
            memberId = "othermember",
            nickname = "다른유저",
            email = "other@example.com",
            socialId = "67890"
        )
    }

    private fun saveFeed(
        member: MemberJpaEntity,
        board: BoardJpaEntity,
        title: String,
        content: String = "내용"
    ): FeedJpaEntity {
        return feedJpaRepository.save(FeedJpaEntity(title = title, content = content, board = board, member = member))
    }

    private fun spreadCreatedAt(feeds: List<FeedJpaEntity>, hours: List<Long>) {
        val createdAts = hours.map { BASE_TIME.plusHours(it) }
        feeds.zip(createdAts).forEach { (feed, createdAt) ->
            jdbcTemplate.update(UPDATE_CREATED_AT, createdAt, feed.id)
        }
        val stored = feeds.map {
            jdbcTemplate.queryForObject(SELECT_CREATED_AT, LocalDateTime::class.java, it.id)
        }
        assertThat(stored).doesNotHaveDuplicates().containsExactlyElementsOf(createdAts)
    }

    private fun requestMyFeeds(memberPk: Long, page: Int, size: Int): ValidatableResponse {
        return RestAssured.given()
            .header("Authorization", getBearerToken(memberPk))
            .queryParam("page", page)
            .queryParam("size", size)
        .`when`()
            .get("/api/v1/members/me/feeds")
        .then()
    }

    private fun assertFeedPage(memberPk: Long, page: Int, expected: List<FeedJpaEntity>, hasNext: Boolean) {
        requestMyFeeds(memberPk, page, size = 2)
            .statusCode(200)
            .body("data.feeds.id", contains(*idsOf(expected)))
            .body("data.currentPage", equalTo(page))
            .body("data.totalElements", equalTo(5))
            .body("data.totalPages", equalTo(3))
            .body("data.hasNext", equalTo(hasNext))
            .body("data.hasPrevious", equalTo(page > 0))
    }

    private fun idsOf(feeds: List<FeedJpaEntity>): Array<Int> = feeds.map { it.id!!.toInt() }.toTypedArray()

    private companion object {
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        const val UPDATE_CREATED_AT = "UPDATE feed SET created_at = ? WHERE id = ?"
        const val SELECT_CREATED_AT = "SELECT created_at FROM feed WHERE id = ?"
    }
}
