package com.example.mykku.contest.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.HibernateStatisticsDelta
import io.restassured.RestAssured
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("콘테스트 공개 상태와 요청당 SQL 수 - 기준 커밋과 같은 수이고, 숨긴 콘테스트 유무·보는 범위와 관계없이 같다")
class ContestVisibilityStatementCountTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    private lateinit var general: MemberJpaEntity
    private lateinit var tester: MemberJpaEntity
    private var boardId: Long = 0

    @BeforeEach
    fun setUp() {
        general = createAndSaveMember(memberId = "general01", email = "general@example.com", socialId = "general")
        tester = createAndSaveMember(memberId = "tester01", email = "tester@example.com", socialId = "tester")
        markTester(tester.id)
        boardId = createAndSaveBoard().id!!
    }

    @Test
    @DisplayName("C1 목록 - 덜 찬 첫 쪽 3문장·꽉 찬 첫 쪽 4문장(기준 커밋 d692221c에서 잰 값)이고, 숨긴 콘테스트가 생겨도 범위마다 같다")
    fun `목록 문장 수`() {
        repeat(2) { saveContest(PUBLIC, general) }
        val before = listOf(statements(general, LIST, 20), statements(general, LIST, 1))
        listOf(TESTER_ONLY, PRIVATE).forEach { saveContest(it, general) }

        val after = listOf(general, tester).map { listOf(statements(it, LIST, 20), statements(it, LIST, 1)) }

        assertThat(before).containsExactly(3L, 4L)
        assertThat(after).containsOnly(before)
    }

    @Test
    @DisplayName(
        "C7 내 수상 - 덜 찬 첫 쪽 6문장·꽉 찬 첫 쪽 7문장(기준 커밋 d692221c에서 잰 값)에 숨김 게시판 id 조회 1문장(2차 CT4)이 " +
            "붙고, 콘테스트 조인으로 늘지 않으며 범위마다 같다"
    )
    fun `내 수상 문장 수`() {
        listOf(general, tester).forEach { member -> repeat(2) { saveContest(PUBLIC, member) } }
        val before = listOf(statements(general, MY_AWARDS, 20), statements(general, MY_AWARDS, 1))
        listOf(general, tester).forEach { member -> listOf(TESTER_ONLY, PRIVATE).forEach { saveContest(it, member) } }

        val after = listOf(general, tester).map { listOf(statements(it, MY_AWARDS, 20), statements(it, MY_AWARDS, 1)) }

        assertThat(before).containsExactly(6L + HIDDEN_BOARD_IDS, 7L + HIDDEN_BOARD_IDS)
        assertThat(after).containsOnly(before)
    }

    private fun statements(member: MemberJpaEntity, path: String, size: Int): Long =
        HibernateStatisticsDelta(entityManagerFactory).statements {
            val response = RestAssured.given().headers(createAuthHeaders(member.id)).queryParam("size", size).get(path)
            assertThat(response.statusCode).isEqualTo(200)
        }

    private fun saveContest(visibility: String, winner: MemberJpaEntity) {
        val now = LocalDateTime.now()
        val entity = ContestJpaEntity(
            title = "문장 수 콘테스트", startedAt = now.minusDays(3), expiredAt = now.plusDays(4),
            status = ContestStatusType.WINNER_SELECTED, thumbnailUrl = "https://example.com/c.jpg"
        )
        val id = contestJpaRepository.save(entity).id!!
        jdbcTemplate.update("UPDATE contest SET visibility = ? WHERE id = ?", visibility, id)
        jdbcTemplate.update(INSERT_FEED, boardId, winner.id)
        val feedId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM feed", Long::class.java)!!
        jdbcTemplate.update(INSERT_PARTICIPATION, winner.id, id, feedId)
        jdbcTemplate.update(INSERT_WINNER, id, feedId)
    }

    private companion object {
        const val PRIVATE = "PRIVATE"
        const val TESTER_ONLY = "TESTER_ONLY"
        const val PUBLIC = "PUBLIC"
        const val HIDDEN_BOARD_IDS = 1L
        const val LIST = "/api/v1/contests?status=ALL"
        const val MY_AWARDS = "/api/v1/contests/my-awards"
        const val INSERT_FEED = "INSERT INTO feed (title, content, like_count, comment_count, board_id, member_id, " +
            "created_at, updated_at) VALUES ('피드', '본문', 0, 0, ?, ?, NOW(6), NOW(6))"
        const val INSERT_PARTICIPATION = "INSERT INTO contest_participation (member_id, contest_id, feed_id, " +
            "created_at, updated_at) VALUES (?, ?, ?, NOW(6), NOW(6))"
        const val INSERT_WINNER = "INSERT INTO contest_winner (winner_rank, award_title, description, " +
            "acceptance_speech, contest_id, participation_id, created_at, updated_at) " +
            "SELECT 1, NULL, '', '', ?, id, NOW(6), NOW(6) FROM contest_participation WHERE feed_id = ?"
    }
}
