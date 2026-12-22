package com.example.mykku.contest.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.contest.application.usecase.GetContestWinnerDetailUseCaseImpl
import com.example.mykku.contest.application.usecase.GetMyAwardContestsUseCaseImpl
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.LogCapture
import com.example.mykku.util.SqlShapes
import com.example.mykku.util.UncheckedRowDelete
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("수상 응답의 숨김 게시판 피드 - 없는 피드와 같은 대체값(제목 빈 문자열, 이미지 = 콘테스트 썸네일)이고 수상 행은 남는다(CT2~CT4, D10)")
class ContestAwardBoardVisibilityControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val rows: FeedFixtureRows by lazy { FeedFixtureRows(jdbcTemplate) }
    private lateinit var general: MemberJpaEntity
    private lateinit var tester: MemberJpaEntity
    private var contestId: Long = 0
    private var publicFeed: Long = 0
    private var hiddenFeed: Long = 0
    private var testerFeed: Long = 0
    private var hiddenBoard: Long = 0
    private var testerBoard: Long = 0

    @BeforeEach
    fun seed() {
        (1..3).forEach { createAndSaveMember(memberId = "spacer$it", email = "sp$it@example.com", socialId = "sp$it") }
        general = createAndSaveMember(memberId = "general01", nickname = "일반", email = "g@example.com", socialId = "g")
        tester = createAndSaveMember(memberId = "tester01", nickname = "테스터", email = "t@example.com", socialId = "t")
        markTester(tester.id)
        val publicBoard = createAndSaveBoard(title = "공개 게시판").id!!
        hiddenBoard = createAndSaveBoard(title = "숨김 게시판").id!!
        testerBoard = createAndSaveBoard(title = "테스터 게시판").id!!
        contestId = rows.contest("수상 콘테스트")
        publicFeed = award(publicBoard, general, rank = 1)
        hiddenFeed = award(hiddenBoard, general, rank = 2)
        testerFeed = award(testerBoard, tester, rank = 3)
        jdbcTemplate.update("UPDATE board SET visibility = 'PRIVATE' WHERE id = ?", hiddenBoard)
        jdbcTemplate.update("UPDATE board SET visibility = 'TESTER_ONLY' WHERE id = ?", testerBoard)
    }

    @Test
    @DisplayName("CT2 수상작 상세 - 숨김 게시판 피드는 feedTitle 빈 문자열·이미지 콘테스트 썸네일이고 feedId·순위·작성자·소감과 WARN 없음은 그대로다")
    fun `수상작 상세`() {
        LogCapture(GetContestWinnerDetailUseCaseImpl::class.java).use { capture ->
            val winners = winnersOf(RestAssured.given().get("/api/v1/contests/$contestId/winners"))

            assertThat(winners.map { it["feedTitle"] }).containsExactly("글", "", "")
            assertThat(winners.map { it["feedImageUrl"] }).containsExactly(image(publicFeed), THUMBNAIL, THUMBNAIL)
            assertThat(winners.map { (it["feedId"] as Number).toLong() })
                .containsExactly(publicFeed, hiddenFeed, testerFeed)
            assertThat(winners.map { it["authorNickname"] }).containsExactly("일반", "일반", "테스터")
            assertThat(capture.messages(Level.WARN)).isEmpty()
        }
    }

    @Test
    @DisplayName("CT3 전체 수상자 목록 - 숨김 게시판 피드의 썸네일 대신 콘테스트 썸네일이고 순위는 그대로다")
    fun `전체 수상자 목록`() {
        val response = ok(RestAssured.given().get("/api/v1/contests/winners"))
        val winners = response.jsonPath().getList<Map<String, Any>>("data.contests[0].winners")

        assertThat(winners.map { it["feedImageUrl"] }).containsExactly(image(publicFeed), THUMBNAIL, THUMBNAIL)
        assertThat(winners.map { it["winnerRank"] }).containsExactly(1, 2, 3)
    }

    @Test
    @DisplayName("CT3 전체 수상자 목록 - 썸네일을 먼저 읽고 그 뒤 숨김 게시판 id 집합·숨김 피드를 읽는다(사이에 숨긴 게시판도 거른다, B-P2b)")
    fun `전체 수상자 목록은 썸네일 뒤에 숨김을 판정한다`() {
        val sql = SqlShapes.shapes(SqlShapes.capture { ok(RestAssured.given().get("/api/v1/contests/winners")) })

        assertThat(sql.indexOf("select feed_image")).isLessThan(sql.indexOf("select board"))
        assertThat(sql.indexOf("select board")).isLessThan(sql.lastIndexOf("select feed"))
    }

    @Test
    @DisplayName("CT4 내 수상 - 일반 회원 본인의 숨김 게시판 수상은 대체값이고 WARN이 없으며, 테스터 본인의 테스터만 게시판 수상은 그대로다")
    fun `내 수상`() {
        LogCapture(GetMyAwardContestsUseCaseImpl::class.java).use { capture ->
            val mine = ok(asMember(general).get(MY_AWARDS)).jsonPath().getList<Map<String, Any>>("data.content")
            val testers = ok(asMember(tester).get(MY_AWARDS)).jsonPath().getList<Map<String, Any>>("data.content")

            assertThat(mine.associate { it["winnerRank"] to it["feedTitle"] })
                .containsEntry(1, "글").containsEntry(2, "")
            assertThat(mine.single { it["winnerRank"] == 2 }["feedImageUrl"]).isEqualTo(THUMBNAIL)
            assertThat(testers.single()["feedTitle"]).isEqualTo("글")
            assertThat(testers.single()["feedImageUrl"]).isEqualTo(image(testerFeed))
            assertThat(capture.messages(Level.WARN)).isEmpty()
        }
    }

    @Test
    @DisplayName("숨김 게시판 수상 행의 응답 모양은 피드 행이 없는 수상 행과 같다(feedTitle·feedImageUrl 값까지)")
    fun `없는 피드와 같은 모양`() {
        val missingFeed = award(hiddenBoard, general, rank = 4)
        UncheckedRowDelete(jdbcTemplate).delete("feed", missingFeed)

        val winners = winnersOf(RestAssured.given().get("/api/v1/contests/$contestId/winners"))

        val hidden = winners.single { (it["feedId"] as Number).toLong() == hiddenFeed } - "feedId" - "winnerId"
        val missing = winners.single { (it["feedId"] as Number).toLong() == missingFeed } - "feedId" - "winnerId"
        assertThat(hidden - "winnerRank").isEqualTo(missing - "winnerRank")
    }

    private fun award(boardId: Long, member: MemberJpaEntity, rank: Int): Long {
        val feedId = rows.feed(boardId, member.id)
        rows.image(feedId, "$feedId.jpg")
        val participationId = rows.participation(contestId, feedId, member.id)
        jdbcTemplate.update(
            "INSERT INTO contest_winner (winner_rank, description, acceptance_speech, contest_id, participation_id, " +
                "created_at, updated_at) VALUES (?, '대상', '소감', ?, ?, NOW(6), NOW(6))",
            rank, contestId, participationId
        )
        return feedId
    }

    private fun winnersOf(response: Response): List<Map<String, Any?>> =
        ok(response).jsonPath().getList("data.winners")

    private fun image(feedId: Long): String = "https://test-bucket.s3.amazonaws.com/feed-images/$feedId.jpg"

    private fun ok(response: Response): Response {
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response
    }

    private fun asMember(member: MemberJpaEntity) = RestAssured.given().headers(createAuthHeaders(member.id))

    private companion object {
        const val MY_AWARDS = "/api/v1/contests/my-awards"
        const val THUMBNAIL = "https://example.com/thumbnail.jpg"
    }
}
