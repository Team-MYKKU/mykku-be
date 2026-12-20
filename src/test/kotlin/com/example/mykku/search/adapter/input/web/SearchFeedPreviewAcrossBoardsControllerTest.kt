package com.example.mykku.search.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.KeywordBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.KeywordBlockJpaRepository
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.HibernateStatisticsDelta
import jakarta.persistence.EntityManagerFactory
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("피드 전체 검색 - 여러 게시판의 미리보기")
class SearchFeedPreviewAcrossBoardsControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    @Autowired
    private lateinit var keywordBlockJpaRepository: KeywordBlockJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    private lateinit var viewer: MemberJpaEntity
    private lateinit var author: MemberJpaEntity
    private lateinit var fixture: Fixture

    @BeforeEach
    fun setUp() {
        viewer = saveMember("viewer")
        author = saveMember("author")
        fixture = saveFixture()
    }

    @Test
    @DisplayName("로그인 요청은 게시판마다 차단을 뺀 매칭 중 최신순·같은 시각이면 id 내림차순 3건을 미리보기로 준다")
    fun `로그인 - 게시판별 미리보기와 개수`() {
        search(viewer)
            .statusCode(200)
            .body("data.boards.boardId", contains(*ints(fixture.first.id, fixture.second.id, fixture.third.id)))
            .body("data.boards.totalCount", contains(4, 3, 1))
            .body("data.boards.hasMore", contains(true, false, false))
            .body("data.boards[0].feeds.id", contains(*ints(fixture.tie(2), fixture.tie(1), fixture.tie(0))))
            .body("data.boards[1].feeds.id", contains(*ints(fixture.spread(2), fixture.spread(1), fixture.spread(0))))
            .body("data.boards[2].feeds.id", contains(*ints(fixture.contentOnly.id)))
    }

    @Test
    @DisplayName("비로그인 요청은 차단을 적용하지 않고 게시판마다 최신순 3건을 미리보기로 준다")
    fun `비로그인 - 게시판별 미리보기와 개수`() {
        search(null)
            .statusCode(200)
            .body("data.boards.boardId", contains(*ints(fixture.first.id, fixture.second.id, fixture.third.id)))
            .body("data.boards.totalCount", contains(6, 4, 1))
            .body("data.boards.hasMore", contains(true, true, false))
            .body("data.boards[0].feeds.id", contains(*ints(fixture.spoiler.id, fixture.byBlocked.id, fixture.tie(2))))
            .body(
                "data.boards[1].feeds.id",
                contains(*ints(fixture.byBlocker.id, fixture.spread(2), fixture.spread(1)))
            )
            .body("data.boards[2].feeds.id", contains(*ints(fixture.contentOnly.id)))
    }

    @Test
    @DisplayName("미리보기는 게시판 수와 상관없이 한 번에 조회해 요약·게시판·미리보기·썸네일 4개 쿼리로 끝난다")
    fun `쿼리 수 - 게시판 수와 무관`() {
        val statements = HibernateStatisticsDelta(entityManagerFactory).statements { search(null).statusCode(200) }

        assertThat(statements).isEqualTo(4)
    }

    private fun saveFixture(): Fixture {
        val first = createAndSaveBoard(title = "아이브")
        val second = createAndSaveBoard(title = "르세라핌")
        val third = createAndSaveBoard(title = "뉴진스")
        saveFeedAt(createAndSaveBoard(title = "기타"), "무관한 글", "본문", BASE_TIME.plusDays(20))
        return Fixture(first, second, third, firstBoardFeeds(first), secondBoardFeeds(second), thirdBoardFeed(third))
    }

    private fun firstBoardFeeds(board: BoardJpaEntity): FirstBoardFeeds {
        val ties = (0 until 3).map { saveFeedAt(board, "컴백 $it", "본문", BASE_TIME) }
        saveFeedAt(board, "컴백 탈퇴", "본문", BASE_TIME.minusHours(1), member = null)
        val blocked = saveMember("iblocked")
        val byBlocked = saveFeedAt(board, "컴백 차단", "본문", BASE_TIME.plusHours(1), member = blocked)
        val spoiler = saveFeedAt(board, "컴백 스포", "본문", BASE_TIME.plusHours(2))
        blockMember(viewer, blocked)
        blockKeyword(viewer, "스포")
        return FirstBoardFeeds(ties, byBlocked, spoiler)
    }

    private fun secondBoardFeeds(board: BoardJpaEntity): SecondBoardFeeds {
        val spread = (0 until 3).map { saveFeedAt(board, "컴백 $it", "본문", BASE_TIME.plusDays(it + 1L)) }
        val blocker = saveMember("blocksme")
        val byBlocker = saveFeedAt(board, "컴백", "본문", BASE_TIME.plusDays(5), member = blocker)
        blockMember(blocker, viewer)
        return SecondBoardFeeds(spread, byBlocker)
    }

    private fun thirdBoardFeed(board: BoardJpaEntity): FeedJpaEntity =
        saveFeedAt(board, "무대", "오늘 컴백 무대", BASE_TIME.plusDays(10))

    private fun search(viewer: MemberJpaEntity?): ValidatableResponse {
        val spec = RestAssured.given()
        return (viewer?.let { spec.headers(createAuthHeaders(it.id)) } ?: spec)
            .queryParam("keyword", "컴백")
            .`when`()
            .get("/api/v1/search/feeds")
            .then()
            .log().ifValidationFails()
    }

    private fun ints(vararg ids: Long?): Array<Int> = ids.map { it!!.toInt() }.toTypedArray()

    private fun saveMember(name: String): MemberJpaEntity =
        createAndSaveMember(memberId = name, email = "$name@example.com", socialId = "social-$name")

    private fun saveFeedAt(
        board: BoardJpaEntity,
        title: String,
        content: String,
        createdAt: LocalDateTime,
        member: MemberJpaEntity? = author
    ): FeedJpaEntity {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = title, content = content, board = board, member = member)
        )
        jdbcTemplate.update("UPDATE feed SET created_at = ? WHERE id = ?", createdAt, feed.id)
        return feed
    }

    private fun blockMember(blocker: MemberJpaEntity, blocked: MemberJpaEntity) {
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocker, blocked = blocked))
    }

    private fun blockKeyword(member: MemberJpaEntity, keyword: String) {
        keywordBlockJpaRepository.save(KeywordBlockJpaEntity(member = member, keyword = keyword))
    }

    private class FirstBoardFeeds(
        val ties: List<FeedJpaEntity>,
        val byBlocked: FeedJpaEntity,
        val spoiler: FeedJpaEntity
    )

    private class SecondBoardFeeds(val spread: List<FeedJpaEntity>, val byBlocker: FeedJpaEntity)

    private class Fixture(
        val first: BoardJpaEntity,
        val second: BoardJpaEntity,
        val third: BoardJpaEntity,
        firstFeeds: FirstBoardFeeds,
        secondFeeds: SecondBoardFeeds,
        val contentOnly: FeedJpaEntity
    ) {
        private val ties = firstFeeds.ties
        private val spreadFeeds = secondFeeds.spread
        val byBlocked = firstFeeds.byBlocked
        val spoiler = firstFeeds.spoiler
        val byBlocker = secondFeeds.byBlocker

        fun tie(index: Int): Long? = ties[index].id

        fun spread(index: Int): Long? = spreadFeeds[index].id
    }

    companion object {
        private val BASE_TIME: LocalDateTime = LocalDateTime.of(2025, 3, 1, 12, 0)
    }
}
