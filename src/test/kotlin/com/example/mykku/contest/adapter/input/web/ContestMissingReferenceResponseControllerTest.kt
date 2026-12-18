package com.example.mykku.contest.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.ByteGolden
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.UncheckedRowDelete
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("콘테스트 응답 현재 동작 - 참조 행(콘테스트·피드)이 없을 때의 빈 값 기본값 (READ-25 기준, FK 검사를 끄고 지운 픽스처)")
class ContestMissingReferenceResponseControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val rows by lazy { FeedFixtureRows(jdbcTemplate) }
    private val unchecked by lazy { UncheckedRowDelete(jdbcTemplate) }
    private lateinit var awardee: MemberJpaEntity
    private lateinit var other: MemberJpaEntity
    private var boardId = 0L

    @BeforeEach
    fun setUp() {
        awardee = createAndSaveMember("awardee", "수상자", "awardee@example.com", "awardee", profileImage = PROFILE)
        other = createAndSaveMember("other", "참여자", "other@example.com", "other")
        boardId = createAndSaveBoard(title = "수상 게시판").id!!
    }

    @Test
    @DisplayName("내 수상 목록 - 콘테스트 행이 없으면 contestTitle·thumbnailUrl이 빈 문자열이고 피드 이미지는 그대로다")
    fun `내 수상 목록 - 콘테스트 없음`() {
        val contestId = contest("사라진 콘테스트")
        val feedId = feed(awardee.id, "수상 피드")
        rows.image(feedId, "awarded.jpg")
        winner(contestId, participation(contestId, feedId, awardee.id), rank = 1)
        assertThat(unchecked.delete("contest", contestId)).isEqualTo(1)

        ByteGolden.assertSame("p41a/contest-my-awards-missing-contest.json", get(awardee, "/api/v1/contests/my-awards"))
    }

    @Test
    @DisplayName("내 수상 목록 - 피드 행이 없으면 feedTitle이 빈 문자열, feedId는 참여 기록 값, 이미지는 콘테스트 썸네일이다")
    fun `내 수상 목록 - 피드 없음`() {
        val contestId = contest("남은 콘테스트")
        val feedId = feed(awardee.id, "사라진 피드")
        winner(contestId, participation(contestId, feedId, awardee.id), rank = 1)
        assertThat(unchecked.delete("feed", feedId)).isEqualTo(1)

        ByteGolden.assertSame("p41a/contest-my-awards-missing-feed.json", get(awardee, "/api/v1/contests/my-awards"))
    }

    @Test
    @DisplayName("수상작 상세 - 피드 행이 없는 수상작은 feedTitle이 빈 문자열, 이미지는 콘테스트 썸네일이고 다른 수상작은 그대로다")
    fun `수상작 상세 - 피드 없음`() {
        val contestId = contest("상세 콘테스트")
        val kept = feed(awardee.id, "남은 수상 피드")
        rows.image(kept, "kept.jpg")
        val missing = feed(other.id, "사라진 수상 피드")
        winner(contestId, participation(contestId, kept, awardee.id), rank = 1)
        winner(contestId, participation(contestId, missing, other.id), rank = 2)
        assertThat(unchecked.delete("feed", missing)).isEqualTo(1)

        val body = get(null, "/api/v1/contests/$contestId/winners")

        ByteGolden.assertSame("p41a/contest-winner-detail-missing-feed.json", body)
    }

    @Test
    @DisplayName("어드민 수상자 저장 - 피드 행이 없는 참여 기록을 고르면 응답 feedTitle이 빈 문자열이고 다른 수상자는 그대로다")
    fun `어드민 수상자 저장 - 피드 없음`() {
        val contestId = contest("저장 콘테스트")
        val kept = participation(contestId, feed(awardee.id, "남은 참여 피드"), awardee.id)
        val missingFeed = feed(other.id, "사라진 참여 피드")
        val missing = participation(contestId, missingFeed, other.id)
        assertThat(unchecked.delete("feed", missingFeed)).isEqualTo(1)

        val body = postWinners(contestId, kept, missing)

        ByteGolden.assertSame("p41a/admin-contest-set-winners-missing-feed.json", body)
    }

    @Test
    @DisplayName("어드민 참여자 화면 - 피드 행이 없는 참여 기록과 현재 수상자는 피드 제목이 빈 값이고 main HTML은 기준 다이제스트와 같다")
    fun `어드민 참여자 화면 - 피드 없음`() {
        val contestId = contest("참여자 콘테스트")
        val kept = participation(contestId, feed(awardee.id, "남은 참여 피드"), awardee.id)
        val missingFeed = feed(other.id, "사라진 참여 피드")
        winner(contestId, participation(contestId, missingFeed, other.id), rank = 1)
        winner(contestId, kept, rank = 2)
        assertThat(unchecked.delete("feed", missingFeed)).isEqualTo(1)

        val html = adminPage("/admin/contest/$contestId/participants")

        ByteGolden.assertSameDigest("p41a/admin-contest-participants-missing-feed.html", mainOf(html))
    }

    private fun contest(title: String): Long {
        val id = rows.contest(title)
        rows.execute("UPDATE contest SET created_at = ?, updated_at = ? WHERE id = ?", CREATED_AT, CREATED_AT, id)
        return id
    }

    private fun feed(memberPk: Long, title: String): Long {
        val id = rows.feed(boardId, memberPk)
        rows.execute(UPDATE_FEED, title, "$title 본문", CREATED_AT, CREATED_AT, id)
        return id
    }

    private fun participation(contestId: Long, feedId: Long, memberPk: Long): Long {
        val id = rows.participation(contestId, feedId, memberPk)
        rows.execute(UPDATE_PARTICIPATION, PARTICIPATED_AT, PARTICIPATED_AT, id)
        return id
    }

    private fun winner(contestId: Long, participationId: Long, rank: Int) {
        rows.execute(INSERT_WINNER, rank, "${rank}위 상", "${rank}위 설명", "${rank}위 소감", contestId, participationId)
    }

    private fun postWinners(contestId: Long, first: Long, second: Long): String {
        val json = """{"winners":[{"participationId":$first,"winnerRank":1,"awardTitle":"대상","description":"설명1"},""" +
            """{"participationId":$second,"winnerRank":2,"awardTitle":"우수상","description":"설명2"}]}"""
        val response = RestAssured.given().sessionId(getAdminSessionId()).contentType(ContentType.JSON).body(json)
            .`when`().post("/admin/api/v1/contests/{contestId}/winners", contestId)
        return bodyOf(response.then().statusCode(200).extract().asByteArray())
    }

    private fun get(member: MemberJpaEntity?, path: String): String {
        val spec: RequestSpecification = RestAssured.given()
        member?.let { spec.headers(createAuthHeaders(it.id)) }
        return bodyOf(spec.`when`().get(path).then().statusCode(200).extract().asByteArray())
    }

    private fun adminPage(path: String): String {
        val response = RestAssured.given().sessionId(getAdminSessionId()).`when`().get(path)
        return bodyOf(response.then().statusCode(200).extract().asByteArray())
    }

    private fun bodyOf(bytes: ByteArray): String = String(bytes, UTF_8)

    private fun mainOf(html: String): String =
        html.substring(html.indexOf("<main"), html.indexOf("</main>") + "</main>".length)

    private companion object {
        const val PROFILE = "https://cdn.example.com/profile/awardee.png"
        const val CREATED_AT = "2026-11-02 10:00:00.123456"
        const val PARTICIPATED_AT = "2026-11-03 11:00:00"
        const val UPDATE_FEED = "UPDATE feed SET title = ?, content = ?, created_at = ?, updated_at = ? WHERE id = ?"
        const val UPDATE_PARTICIPATION =
            "UPDATE contest_participation SET created_at = ?, updated_at = ? WHERE id = ?"
        const val INSERT_WINNER = "INSERT INTO contest_winner (winner_rank, award_title, description, " +
            "acceptance_speech, contest_id, participation_id, created_at, updated_at) " +
            "VALUES (?, ?, ?, ?, ?, ?, '2026-12-01 09:00:00', '2026-12-01 09:00:00')"
    }
}
