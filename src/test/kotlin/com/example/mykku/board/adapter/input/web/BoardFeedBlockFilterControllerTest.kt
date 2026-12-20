package com.example.mykku.board.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeFeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("보드 피드 목록·인기 피드의 차단 필터 통합 테스트")
class BoardFeedBlockFilterControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var likeFeedJpaRepository: LikeFeedJpaRepository

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var board: BoardJpaEntity
    private lateinit var viewer: MemberJpaEntity
    private lateinit var author: MemberJpaEntity
    private lateinit var iBlocked: MemberJpaEntity
    private lateinit var blocksMe: MemberJpaEntity
    private lateinit var leaver: MemberJpaEntity
    private lateinit var likers: List<MemberJpaEntity>

    @BeforeEach
    fun setUp() {
        saveDecoyFeeds()
        board = createAndSaveBoard()
        viewer = saveMember("viewer")
        author = saveMember("author")
        iBlocked = saveMember("iblocked")
        blocksMe = saveMember("blocksme")
        leaver = saveMember("leaver")
        likers = (1..3).map { saveMember("liker$it") }
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = viewer, blocked = iBlocked))
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocksMe, blocked = viewer))
        registerBlockedKeyword("SPOIL")
    }

    @Test
    @DisplayName("로그인 목록 - 차단 관계 회원 피드와 제목·본문에 차단 키워드가 든 피드는 빠지고 탈퇴 회원 피드는 남는다")
    fun `로그인 보드 피드 목록은 양방향 차단 회원과 차단 키워드 피드를 빼고 탈퇴 회원 피드는 남긴다`() {
        val feeds = saveMixedFeeds()

        requestBoardFeeds(createAuthHeaders(viewer.id))
            .statusCode(200)
            .body("data.feeds.id", contains(*idsOf(feeds, LEAVER_FEED, NEWER_FEED, OLDER_FEED)))
            .body("data.feeds[0].author", nullValue())
    }

    @Test
    @DisplayName("비로그인 목록 - 차단 관계와 차단 키워드가 있어도 거르지 않고 모든 피드를 created_at 내림차순으로 준다")
    fun `비로그인 보드 피드 목록은 차단 필터를 적용하지 않는다`() {
        val feeds = saveMixedFeeds()
        val newestFirst = arrayOf(
            CONTENT_KEYWORD_FEED, I_BLOCKED_FEED, LEAVER_FEED, TITLE_KEYWORD_FEED,
            BLOCKS_ME_FEED, NEWER_FEED, OLDER_FEED
        )

        requestBoardFeeds(emptyMap())
            .statusCode(200)
            .body("data.feeds.id", contains(*idsOf(feeds, *newestFirst)))
    }

    @Test
    @DisplayName("로그인 목록 - 페이지를 자른 뒤 거르므로 feeds가 size보다 적어도 totalElements·totalPages·hasNext는 필터 전 값이다")
    fun `로그인 보드 피드 목록의 페이지 메타는 차단 필터 전 값이다`() {
        val firstPageVisible = saveFeedAt(author, "첫 페이지에 남는 글", hours = 3)
        val secondPageVisible = saveFeedAt(author, "둘째 페이지에 남는 글", hours = 1)
        saveFeedAt(iBlocked, I_BLOCKED_FEED, hours = 4)
        saveFeedAt(author, TITLE_KEYWORD_FEED, hours = 2)
        saveFeedAt(blocksMe, BLOCKS_ME_FEED, hours = 0)

        assertFilteredPage(page = 0, visible = firstPageVisible, hasNext = true)
        assertFilteredPage(page = 1, visible = secondPageVisible, hasNext = false)
    }

    @Test
    @DisplayName("로그인 인기 피드 - 상위 3개에서 차단 피드를 뺀 뒤 rank를 1부터 다시 매기고 4위 피드로 채우지 않는다")
    fun `로그인 인기 피드는 상위 3개에서 차단 피드를 빼고 남은 피드에 rank를 다시 매긴다`() {
        savePopularFeed(blocksMe, "나를 차단한 회원의 인기 글", likes = 3)
        savePopularFeed(author, "SPOILER 인기 글", likes = 2)
        val third = savePopularFeed(author, "세 번째 인기 글", likes = 1)
        savePopularFeed(author, "네 번째 글", likes = 0)

        requestPopularFeeds(createAuthHeaders(viewer.id))
            .statusCode(200)
            .body("data.feeds.id", contains(third.id!!.toInt()))
            .body("data.feeds.rank", contains(1))
    }

    @Test
    @DisplayName("로그인 인기 피드 - 내가 차단한 회원 피드와 본문에 차단 키워드가 든 피드는 빠지고 탈퇴 회원 피드는 남는다")
    fun `로그인 인기 피드는 탈퇴 회원 피드를 회원 차단으로 빼지 않는다`() {
        val leaverFeed = savePopularFeed(leaver, LEAVER_FEED, likes = 3)
        savePopularFeed(iBlocked, I_BLOCKED_FEED, likes = 2)
        savePopularFeed(author, CONTENT_KEYWORD_FEED, likes = 1, content = CONTENT_WITH_KEYWORD)
        withdraw(leaver)

        requestPopularFeeds(createAuthHeaders(viewer.id))
            .statusCode(200)
            .body("data.feeds.id", contains(leaverFeed.id!!.toInt()))
            .body("data.feeds.rank", contains(1))
    }

    @Test
    @DisplayName("비로그인 인기 피드 - 차단 관계와 차단 키워드가 있어도 거르지 않고 상위 3개를 rank 1~3으로 준다")
    fun `비로그인 인기 피드는 차단 필터를 적용하지 않는다`() {
        val first = savePopularFeed(iBlocked, I_BLOCKED_FEED, likes = 3)
        val second = savePopularFeed(author, TITLE_KEYWORD_FEED, likes = 2, content = CONTENT_WITH_KEYWORD)
        val third = savePopularFeed(blocksMe, BLOCKS_ME_FEED, likes = 1)

        requestPopularFeeds(emptyMap())
            .statusCode(200)
            .body("data.feeds.id", contains(first.id!!.toInt(), second.id!!.toInt(), third.id!!.toInt()))
            .body("data.feeds.rank", contains(1, 2, 3))
    }

    private fun saveMixedFeeds(): Map<String, FeedJpaEntity> {
        val feeds = listOf(
            saveFeedAt(author, OLDER_FEED, hours = 0),
            saveFeedAt(iBlocked, I_BLOCKED_FEED, hours = 5),
            saveFeedAt(author, TITLE_KEYWORD_FEED, hours = 3),
            saveFeedAt(blocksMe, BLOCKS_ME_FEED, hours = 2),
            saveFeedAt(author, CONTENT_KEYWORD_FEED, hours = 6, content = CONTENT_WITH_KEYWORD),
            saveFeedAt(leaver, LEAVER_FEED, hours = 4),
            saveFeedAt(author, NEWER_FEED, hours = 1)
        )
        withdraw(leaver)
        return feeds.associateBy { it.title }
    }

    private fun assertFilteredPage(page: Int, visible: FeedJpaEntity, hasNext: Boolean) {
        requestBoardFeeds(createAuthHeaders(viewer.id), page, size = PAGE_SIZE)
            .statusCode(200)
            .body("data.feeds.id", contains(visible.id!!.toInt()))
            .body("data.currentPage", equalTo(page))
            .body("data.size", equalTo(PAGE_SIZE))
            .body("data.totalElements", equalTo(5))
            .body("data.totalPages", equalTo(2))
            .body("data.hasNext", equalTo(hasNext))
            .body("data.hasPrevious", equalTo(page > 0))
    }

    private fun saveFeedAt(
        member: MemberJpaEntity,
        title: String,
        hours: Long,
        content: String = PLAIN_CONTENT
    ): FeedJpaEntity {
        val feed = saveFeed(member, title, content)
        jdbcTemplate.update(UPDATE_FEED_CREATED_AT, BASE_TIME.plusHours(hours), feed.id)
        return feed
    }

    private fun savePopularFeed(
        member: MemberJpaEntity,
        title: String,
        likes: Int,
        content: String = PLAIN_CONTENT
    ): FeedJpaEntity {
        val feed = saveFeed(member, title, content)
        likers.take(likes).forEach { likeFeedJpaRepository.save(LikeFeedJpaEntity(member = it, feed = feed)) }
        return feed
    }

    private fun saveFeed(member: MemberJpaEntity, title: String, content: String): FeedJpaEntity =
        feedJpaRepository.save(FeedJpaEntity(title = title, content = content, board = board, member = member))

    private fun saveDecoyFeeds() {
        val decoyBoard = createAndSaveBoard(title = "다른 게시판")
        repeat(DECOY_FEED_COUNT) {
            feedJpaRepository.save(
                FeedJpaEntity(title = "다른 게시판 글", content = PLAIN_CONTENT, board = decoyBoard, member = null)
            )
        }
    }

    private fun saveMember(name: String): MemberJpaEntity =
        createAndSaveMember(memberId = name, email = "$name@example.com", socialId = "social-$name")

    private fun registerBlockedKeyword(keyword: String) {
        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .contentType(ContentType.JSON)
            .body(mapOf("keyword" to keyword))
            .`when`()
            .post("/api/v1/blocks/keywords")
            .then()
            .statusCode(201)
    }

    private fun requestBoardFeeds(headers: Map<String, String>, page: Int = 0, size: Int = 20): ValidatableResponse =
        RestAssured.given()
            .headers(headers)
            .queryParam("page", page)
            .queryParam("size", size)
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds", board.id)
            .then()

    private fun requestPopularFeeds(headers: Map<String, String>): ValidatableResponse =
        RestAssured.given()
            .headers(headers)
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds/popular", board.id)
            .then()

    private fun idsOf(feeds: Map<String, FeedJpaEntity>, vararg titles: String): Array<Int> =
        titles.map { feeds.getValue(it).id!!.toInt() }.toTypedArray()

    private companion object {
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        const val UPDATE_FEED_CREATED_AT = "UPDATE feed SET created_at = ? WHERE id = ?"
        const val DECOY_FEED_COUNT = 10
        const val PAGE_SIZE = 3
        const val PLAIN_CONTENT = "평범한 본문"
        const val CONTENT_WITH_KEYWORD = "어제 무대 Spoiled 후기"
        const val OLDER_FEED = "평범한 옛 글"
        const val NEWER_FEED = "평범한 새 글"
        const val I_BLOCKED_FEED = "내가 차단한 회원의 글"
        const val BLOCKS_ME_FEED = "나를 차단한 회원의 글"
        const val TITLE_KEYWORD_FEED = "SPOILER 주의"
        const val CONTENT_KEYWORD_FEED = "무대 후기"
        const val LEAVER_FEED = "탈퇴한 회원의 글"
    }
}
