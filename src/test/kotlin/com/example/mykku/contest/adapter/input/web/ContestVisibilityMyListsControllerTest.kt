package com.example.mykku.contest.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.path.json.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("콘테스트 공개 상태 노출 통합 테스트 - 내 수상(C7)·수상 피드(C8)·미리보기(C9)·내 참여(C10)에서 숨긴 콘테스트가 빠진다")
class ContestVisibilityMyListsControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var general: MemberJpaEntity
    private lateinit var tester: MemberJpaEntity
    private var boardId: Long = 0

    @BeforeEach
    fun setUp() {
        (1..3).forEach { createAndSaveMember(memberId = "spacer$it", email = "sp$it@example.com", socialId = "sp$it") }
        general = createAndSaveMember(memberId = "general01", email = "general@example.com", socialId = "general")
        tester = createAndSaveMember(memberId = "tester01", email = "tester@example.com", socialId = "tester")
        markTester(tester.id)
        boardId = createAndSaveBoard().id!!
    }

    @Nested
    @DisplayName("C7~C9 내 수상")
    inner class MyAwards {

        private lateinit var wins: Map<String, Win>
        private lateinit var testerWins: Map<String, Win>

        @BeforeEach
        fun seed() {
            wins = saveWins(general)
            testerWins = saveWins(tester)
        }

        @Test
        @DisplayName("내 수상 - 일반 회원은 공개 콘테스트 수상만 최근 순으로 받고 빈 문자열로 채운 행이 없으며 꽉 찬 첫 쪽 개수도 맞다")
        fun `내 수상`() {
            val all = page(general, MY_AWARDS)
            val first = page(general, "$MY_AWARDS?size=1")

            assertThat(all.getList("data.content.contestId", Long::class.java))
                .containsExactlyElementsOf(contests("p3", "p2", "p1"))
            assertThat(all.getList("data.content.contestTitle", String::class.java)).doesNotContain("")
            assertThat(first.getLong("data.totalElements")).isEqualTo(3)
            assertThat(page(tester, "$MY_AWARDS?size=1").getLong("data.totalElements")).isEqualTo(4)
        }

        @Test
        @DisplayName("수상 피드 - 일반 회원은 공개 콘테스트 수상 피드만, 테스터는 테스터만 콘테스트 수상 피드도 받고 비공개는 둘 다 빠진다")
        fun `수상 피드`() {
            val feedIds = page(general, "$MY_AWARDS/feeds").getList("data.feeds.id", Long::class.java)
            val testerFeedIds = page(tester, "$MY_AWARDS/feeds").getList("data.feeds.id", Long::class.java)

            assertThat(feedIds).containsExactlyInAnyOrderElementsOf(feeds(wins, "p1", "p2", "p3"))
            assertThat(testerFeedIds).containsExactlyInAnyOrderElementsOf(feeds(testerWins, "p1", "p2", "tester", "p3"))
        }

        @Test
        @DisplayName("미리보기 - 가장 최근 수상이 숨긴 콘테스트여도 보이는 수상 3개를 받는다(거른 뒤 3개를 자른다)")
        fun `미리보기`() {
            val newestHidden = saveWin(general, TESTER_ONLY, minute = 10)

            val preview = previewIds(general)

            assertThat(preview).containsExactlyElementsOf(contests("p3", "p2", "p1"))
                .doesNotContain(newestHidden.contestId)
            assertThat(previewIds(tester))
                .containsExactlyElementsOf(listOf("p3", "tester", "p2").map { testerWins.getValue(it).contestId })
        }

        private fun contests(vararg names: String): List<Long> = names.map { wins.getValue(it).contestId }

        private fun feeds(source: Map<String, Win>, vararg names: String): List<Long> =
            names.map { source.getValue(it).feedId }

        private fun saveWins(member: MemberJpaEntity): Map<String, Win> =
            WIN_ROWS.mapIndexed { minute, (name, visibility) -> name to saveWin(member, visibility, minute) }.toMap()

        private fun previewIds(member: MemberJpaEntity): List<Long> =
            page(member, "$MY_AWARDS/preview").getList("data.contestId", Long::class.java)
    }

    @Nested
    @DisplayName("C10 내 참여 콘테스트")
    inner class MyContests {

        @Test
        @DisplayName("숨긴 콘테스트 참여는 일반 회원 목록과 꽉 찬 첫 쪽 개수에서 빠지고, 테스터는 테스터만을 받되 비공개는 받지 않는다")
        fun `내 참여 콘테스트`() {
            val testerOnly = saveContest(TESTER_ONLY)
            val private = saveContest(PRIVATE)
            val public = saveContest(PUBLIC)
            listOf(general, tester).forEach { member ->
                val order = listOf(public, private, testerOnly)
                order.forEachIndexed { minute, id -> insertParticipation(member, id, minute) }
            }

            val generalPage = page(general, "/api/v1/members/me/contests?size=1")

            assertThat(generalPage.getList("data.content.id", Long::class.java)).containsExactly(public)
            assertThat(generalPage.getLong("data.totalElements")).isEqualTo(1)
            val testerIds = page(tester, "/api/v1/members/me/contests").getList("data.content.id", Long::class.java)
            assertThat(testerIds).containsExactly(testerOnly, public)
        }
    }

    private fun saveWin(member: MemberJpaEntity, visibility: String, minute: Int): Win {
        val contestId = saveContest(visibility)
        val participationId = insertParticipation(member, contestId, minute)
        jdbcTemplate.update(INSERT_WINNER, contestId, participationId, at(minute), at(minute))
        val feedId = jdbcTemplate.queryForObject(
            "SELECT feed_id FROM contest_participation WHERE id = ?", Long::class.java, participationId
        )!!
        return Win(contestId, feedId)
    }

    private fun saveContest(visibility: String): Long {
        val now = LocalDateTime.now()
        val entity = ContestJpaEntity(
            title = "콘테스트", startedAt = now.minusDays(10), expiredAt = now.minusDays(1),
            status = ContestStatusType.WINNER_SELECTED, thumbnailUrl = "https://example.com/c.jpg"
        )
        val id = contestJpaRepository.save(entity).id!!
        jdbcTemplate.update("UPDATE contest SET visibility = ? WHERE id = ?", visibility, id)
        return id
    }

    private fun insertParticipation(member: MemberJpaEntity, contestId: Long, minute: Int): Long {
        jdbcTemplate.update(INSERT_FEED, "피드$contestId-${member.id}", boardId, member.id)
        val feedId = jdbcTemplate.queryForObject(
            "SELECT MAX(id) FROM feed WHERE member_id = ?", Long::class.java, member.id
        )!!
        jdbcTemplate.update(INSERT_PARTICIPATION, member.id, contestId, feedId, at(minute), at(minute))
        return jdbcTemplate.queryForObject(
            "SELECT id FROM contest_participation WHERE feed_id = ?", Long::class.java, feedId
        )!!
    }

    private fun at(minute: Int): LocalDateTime = BASE.plusMinutes(minute.toLong())

    private fun page(member: MemberJpaEntity, path: String): JsonPath {
        val response = RestAssured.given().headers(createAuthHeaders(member.id)).get(path)
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response.jsonPath()
    }

    private data class Win(val contestId: Long, val feedId: Long)

    private companion object {
        const val PRIVATE = "PRIVATE"
        const val TESTER_ONLY = "TESTER_ONLY"
        const val PUBLIC = "PUBLIC"
        const val INSERT_FEED = "INSERT INTO feed (title, content, like_count, comment_count, board_id, member_id, " +
            "created_at, updated_at) VALUES (?, '본문', 0, 0, ?, ?, NOW(6), NOW(6))"
        const val INSERT_PARTICIPATION = "INSERT INTO contest_participation (member_id, contest_id, feed_id, " +
            "created_at, updated_at) VALUES (?, ?, ?, ?, ?)"
        const val INSERT_WINNER = "INSERT INTO contest_winner (winner_rank, award_title, description, " +
            "acceptance_speech, contest_id, participation_id, created_at, updated_at) " +
            "VALUES (1, NULL, '', '', ?, ?, ?, ?)"
        const val MY_AWARDS = "/api/v1/contests/my-awards"
        val WIN_ROWS = listOf(
            "p1" to PUBLIC, "p2" to PUBLIC, "tester" to TESTER_ONLY, "p3" to PUBLIC, "private" to PRIVATE
        )
        val BASE: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
