package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.FeedFixtureRows
import io.restassured.RestAssured
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("게시판을 가로지르는 목록 - 내 피드·전체 검색·수상 피드에서 숨김 게시판의 피드는 목록·개수에서 빠진다(F12·F13·CT5)")
class FeedCrossBoardVisibilityControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val rows: FeedFixtureRows by lazy { FeedFixtureRows(jdbcTemplate) }
    private lateinit var general: MemberJpaEntity
    private lateinit var tester: MemberJpaEntity
    private lateinit var boards: Map<String, Long>

    @BeforeEach
    fun seed() {
        (1..3).forEach { createAndSaveMember(memberId = "spacer$it", email = "sp$it@example.com", socialId = "sp$it") }
        general = createAndSaveMember(memberId = "general01", email = "general@example.com", socialId = "general")
        tester = createAndSaveMember(memberId = "tester01", email = "tester@example.com", socialId = "tester")
        markTester(tester.id)
        boards = listOf(PUBLIC, TESTER_ONLY, PRIVATE, "PUBLIC2").associateWith { createAndSaveBoard(title = it).id!! }
    }

    @Nested
    @DisplayName("F12 내 피드")
    inner class MyFeeds {

        private lateinit var feedsByBoard: Map<String, List<Long>>

        @BeforeEach
        fun seedFeeds() {
            feedsByBoard = boards.mapValues { (_, boardId) ->
                (1..2).map { feedAt(boardId, general, TIE) } + feedAt(boardId, tester, TIE)
            }
        }

        @Test
        @DisplayName("숨긴 게시판의 자기 글은 작성자 본인 목록에서도 빠지고, 남은 글의 순서는 숨기기 전 순서에서 그 글만 뺀 것과 같다")
        fun `숨김 게시판 자기 글은 빠지고 순서는 그대로`() {
            val before = myFeedIds(general, 20)

            hide(TESTER_ONLY, PRIVATE)

            val hiddenIds = feedsByBoard.getValue(TESTER_ONLY) + feedsByBoard.getValue(PRIVATE)
            assertThat(myFeedIds(general, 20)).containsExactlyElementsOf(before - hiddenIds.toSet())
        }

        @Test
        @DisplayName("꽉 찬 첫 쪽(size=1)의 개수·쪽 수도 보이는 게시판의 글만 세고, 테스터는 테스터만 게시판 자기 글도 받는다")
        fun `개수와 테스터`() {
            hide(TESTER_ONLY, PRIVATE)

            assertThat(myFeeds(general, 1).jsonPath().getLong("data.totalElements")).isEqualTo(4)
            assertThat(myFeeds(general, 1).jsonPath().getInt("data.totalPages")).isEqualTo(4)
            val testerFeeds = listOf(PUBLIC, "PUBLIC2", TESTER_ONLY).map { feedsByBoard.getValue(it)[2] }
            assertThat(myFeedIds(tester, 20)).containsExactlyInAnyOrderElementsOf(testerFeeds)
        }

        @Test
        @DisplayName("숨긴 게시판을 만들기 전후로 공개 게시판에만 글이 있는 회원의 내 피드 응답 본문이 같다")
        fun `숨긴 게시판 전후 공개 응답`() {
            val member = createAndSaveMember(memberId = "plain01", email = "plain@example.com", socialId = "plain")
            feedAt(boards.getValue(PUBLIC), member, TIE)
            val before = body(myFeeds(member, 20))

            hide(TESTER_ONLY, PRIVATE)

            assertThat(body(myFeeds(member, 20))).isEqualTo(before)
        }
    }

    @Nested
    @DisplayName("F13 전체 검색")
    inner class Search {

        @BeforeEach
        fun seedFeeds() {
            boards.values.forEach { boardId -> repeat(2) { feedAt(boardId, general, TIE) } }
            hide(TESTER_ONLY, PRIVATE)
        }

        @Test
        @DisplayName("비로그인·일반 회원은 숨김 게시판 묶음을 받지 않고, 테스터는 테스터만 묶음도 받으며 비공개는 아무도 받지 않는다")
        fun `검색 묶음`() {
            val publicGroups = listOf(boards.getValue(PUBLIC), boards.getValue("PUBLIC2"))

            assertThat(groupBoardIds(RestAssured.given())).containsExactlyInAnyOrderElementsOf(publicGroups)
            assertThat(groupBoardIds(asMember(general))).containsExactlyInAnyOrderElementsOf(publicGroups)
            assertThat(groupBoardIds(asMember(tester)))
                .containsExactlyInAnyOrderElementsOf(publicGroups + boards.getValue(TESTER_ONLY))
        }

        @Test
        @DisplayName("남은 묶음의 건수·미리보기는 숨김 게시판과 무관하게 그대로다")
        fun `남은 묶음은 그대로`() {
            val groups = search(asMember(general)).jsonPath().getList<Map<String, Any>>("data.boards")

            assertThat(groups).allSatisfy { group ->
                assertThat(group["totalCount"]).isEqualTo(2)
                assertThat(group["feeds"] as List<*>).hasSize(2)
            }
        }

        @Test
        @DisplayName("모든 묶음이 숨김 게시판이면 빈 결과다")
        fun `모두 숨김이면 빈 결과`() {
            hide(PUBLIC, "PUBLIC2")

            assertThat(groupBoardIds(asMember(general))).isEmpty()
        }
    }

    @Nested
    @DisplayName("F13 전체 검색 공개 응답 바이트")
    inner class SearchBytes {

        @Test
        @DisplayName("숨긴 게시판에 검색어가 맞는 글을 만들기 전후로 일반 회원의 검색 응답 본문(묶음 순서 포함)이 같다")
        fun `숨긴 게시판 전후 공개 응답`() {
            listOf(PUBLIC, "PUBLIC2").forEach { name -> repeat(2) { feedAt(boards.getValue(name), general, TIE) } }
            val before = body(search(asMember(general)))

            listOf(TESTER_ONLY, PRIVATE).forEach { name -> repeat(3) { feedAt(boards.getValue(name), general, TIE) } }
            hide(TESTER_ONLY, PRIVATE)

            assertThat(body(search(asMember(general)))).isEqualTo(before)
        }
    }

    @Nested
    @DisplayName("CT5 내 수상 피드")
    inner class AwardFeeds {

        private lateinit var awardFeeds: Map<String, Long>

        @BeforeEach
        fun seedAwards() {
            val contestId = rows.contest("수상 콘테스트")
            awardFeeds = boards.keys.associateWith { board ->
                feedAt(boards.getValue(board), general, TIE).also { feedId ->
                    rows.winner(contestId, rows.participation(contestId, feedId, general.id))
                }
            }
        }

        @Test
        @DisplayName("숨긴 게시판의 수상 피드는 목록과 꽉 찬 첫 쪽 개수에서 빠지고 남은 순서는 그대로다")
        fun `수상 피드 목록과 개수`() {
            val before = awardFeedIds(general, 20)

            hide(TESTER_ONLY, PRIVATE)

            val hidden = setOf(awardFeeds.getValue(TESTER_ONLY), awardFeeds.getValue(PRIVATE))
            assertThat(awardFeedIds(general, 20)).containsExactlyElementsOf(before - hidden)
            assertThat(awardFeeds(general, 1).jsonPath().getLong("data.totalElements")).isEqualTo(2)
            assertThat(awardFeeds(general, 1).jsonPath().getInt("data.totalPages")).isEqualTo(2)
        }

        @Test
        @DisplayName("숨긴 게시판을 만들기 전후로 공개 게시판 수상 피드만 있는 회원의 응답 본문이 같다")
        fun `숨긴 게시판 전후 공개 응답`() {
            jdbcTemplate.update("DELETE FROM contest_winner")
            val contestId = rows.contest("공개 수상")
            rows.winner(contestId, rows.participation(contestId, awardFeeds.getValue(PUBLIC), general.id))
            val before = body(awardFeeds(general, 20))

            hide(TESTER_ONLY, PRIVATE)

            assertThat(body(awardFeeds(general, 20))).isEqualTo(before)
        }
    }

    private fun feedAt(boardId: Long, member: MemberJpaEntity, createdAt: LocalDateTime): Long {
        val feedId = rows.feed(boardId, member.id)
        jdbcTemplate.update("UPDATE feed SET created_at = ? WHERE id = ?", createdAt, feedId)
        return feedId
    }

    private fun hide(vararg names: String) = names.forEach { name ->
        val visibility = if (name == TESTER_ONLY) TESTER_ONLY else PRIVATE
        jdbcTemplate.update("UPDATE board SET visibility = ? WHERE id = ?", visibility, boards.getValue(name))
    }

    private fun myFeedIds(member: MemberJpaEntity, size: Int): List<Long> =
        myFeeds(member, size).jsonPath().getList("data.feeds.id", Long::class.java)

    private fun myFeeds(member: MemberJpaEntity, size: Int): Response =
        ok(asMember(member).queryParam("size", size).get("/api/v1/members/me/feeds"))

    private fun awardFeedIds(member: MemberJpaEntity, size: Int): List<Long> =
        awardFeeds(member, size).jsonPath().getList("data.feeds.id", Long::class.java)

    private fun awardFeeds(member: MemberJpaEntity, size: Int): Response =
        ok(asMember(member).queryParam("size", size).get("/api/v1/contests/my-awards/feeds"))

    private fun groupBoardIds(viewer: RequestSpecification): List<Long> =
        search(viewer).jsonPath().getList("data.boards.boardId", Long::class.java)

    private fun search(viewer: RequestSpecification): Response =
        ok(viewer.queryParam("keyword", "글").get("/api/v1/search/feeds"))

    private fun ok(response: Response): Response {
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response
    }

    private fun body(response: Response): String = String(response.asByteArray(), Charsets.UTF_8)

    private fun asMember(member: MemberJpaEntity): RequestSpecification =
        RestAssured.given().headers(createAuthHeaders(member.id))

    private companion object {
        const val PRIVATE = "PRIVATE"
        const val TESTER_ONLY = "TESTER_ONLY"
        const val PUBLIC = "PUBLIC"
        val TIE: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
