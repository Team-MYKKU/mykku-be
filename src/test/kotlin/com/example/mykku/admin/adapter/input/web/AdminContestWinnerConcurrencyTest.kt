package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.util.LockWaits
import com.example.mykku.util.RowLockBlocker
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName("어드민 수상자 선정 경합 - 콘테스트 행 잠금으로 차례로 처리해 늦은 요청도 200이고 참여작마다 수상 행은 하나다 (BUG-13)")
class AdminContestWinnerConcurrencyTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private val executor = Executors.newFixedThreadPool(RACERS)
    private lateinit var lockWaits: LockWaits
    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        lockWaits = LockWaits(jdbcTemplate).also { it.requirePerformanceSchema() }
        fillConnectionPool(RACERS + 2)
        adminSessionId = getAdminSessionId()
    }

    @AfterEach
    fun tearDown() {
        executor.shutdownNow()
    }

    @Test
    fun `같은 목록으로 겹친 첫 선정은 둘 다 200이고 수상 행은 하나이며 늦은 요청은 앞 요청의 수상 행을 다시 쓴다`() {
        val contestId = saveExpiredContest()
        val entry = participate(contestId, "first")
        val body = listOf(winner(entry.participationId, 1))

        val responses = raceBehindContestLock(contestId, body)

        assertThat(responses.map { it.statusCode() }).containsOnly(200)
        assertThat(responses.map { it.path<Int>("data.winners[0].winnerId") }.distinct()).hasSize(1)
        assertThat(winnerRows(contestId)).containsExactly(entry.participationId to 1)
        assertThat(contestStatus(contestId)).isEqualTo(ContestStatusType.WINNER_SELECTED.name)
    }

    @Test
    fun `이미 선정한 콘테스트에 같은 참여작을 겹쳐 더해도 둘 다 200이고 수상 행이 겹치지 않아 수상 여부 조회가 200이다`() {
        val contestId = saveExpiredContest()
        val kept = participate(contestId, "kept")
        val added = participate(contestId, "added")
        assertThat(postWinners(contestId, listOf(winner(kept.participationId, 1))).statusCode()).isEqualTo(200)
        val body = listOf(winner(kept.participationId, 1), winner(added.participationId, 2))

        val (early, late) = raceParkedOnParticipation(added.participationId, contestId, body, body)

        assertThat(listOf(early.statusCode(), late.statusCode())).containsOnly(200)
        assertThat(winnerRows(contestId))
            .containsExactlyInAnyOrder(kept.participationId to 1, added.participationId to 2)
        assertThat(myWinnerStatus(contestId, added.memberPk).statusCode()).isEqualTo(200)
    }

    @Test
    fun `서로 다른 목록으로 겹친 선정은 둘 다 200이고 최종 수상자는 늦은 요청의 목록이다`() {
        val contestId = saveExpiredContest()
        val first = participate(contestId, "first")
        val second = participate(contestId, "second")
        val third = participate(contestId, "third")
        val lateBody = listOf(winner(second.participationId, 1), winner(third.participationId, 2))

        val earlyBody = listOf(winner(first.participationId, 1))

        val (early, late) = raceParkedOnParticipation(first.participationId, contestId, earlyBody, lateBody)

        assertThat(listOf(early.statusCode(), late.statusCode())).containsOnly(200)
        assertThat(winnerRows(contestId))
            .containsExactlyInAnyOrder(second.participationId to 1, third.participationId to 2)
        assertThat(contestStatus(contestId)).isEqualTo(ContestStatusType.WINNER_SELECTED.name)
    }

    private fun raceBehindContestLock(
        contestId: Long,
        body: List<Map<String, Any>>
    ): List<ExtractableResponse<Response>> =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("contest", contestId)
            val requests = List(RACERS) { executor.submit(Callable { postWinners(contestId, body) }) }
            lockWaits.awaitRowLockWaits(RACERS)
            blocker.commit()
            requests.map { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
        }

    private fun raceParkedOnParticipation(
        participationId: Long,
        contestId: Long,
        earlyBody: List<Map<String, Any>>,
        lateBody: List<Map<String, Any>>
    ): Pair<ExtractableResponse<Response>, ExtractableResponse<Response>> =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("contest_participation", participationId)
            val early = executor.submit(Callable { postWinners(contestId, earlyBody) })
            lockWaits.awaitRowLockWaits(1)
            val late = executor.submit(Callable { postWinners(contestId, lateBody) })
            lockWaits.awaitRowLockWaitsOrDone(RACERS, late)
            blocker.commit()
            early.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to late.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

    private fun saveExpiredContest(): Long = contestJpaRepository.save(
        ContestJpaEntity(
            title = "경합 공모전",
            startedAt = LocalDateTime.now().minusDays(10),
            expiredAt = LocalDateTime.now().minusDays(1),
            thumbnailUrl = "https://example.com/contest.jpg"
        )
    ).id!!

    private fun participate(contestId: Long, key: String): Entry {
        val member = createAndSaveMember(
            memberId = key, nickname = "회원-$key", email = "$key@example.com", socialId = "social-$key"
        )
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "참여작-$key", content = "참여작 내용", member = member, board = createAndSaveBoard())
        )
        val contest = contestJpaRepository.findById(contestId).orElseThrow()
        val participation = ContestParticipationJpaEntity(member = member, contest = contest, feed = feed)
        return Entry(contestParticipationJpaRepository.save(participation).id!!, member.id)
    }

    private fun winner(participationId: Long, winnerRank: Int): Map<String, Any> = mapOf(
        "participationId" to participationId,
        "winnerRank" to winnerRank,
        "awardTitle" to "${winnerRank}등상",
        "description" to "${winnerRank}등 수상작"
    )

    private fun postWinners(contestId: Long, winners: List<Map<String, Any>>): ExtractableResponse<Response> =
        RestAssured.given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(mapOf("winners" to winners))
            .`when`()
            .post("/admin/api/v1/contests/{contestId}/winners", contestId)
            .then()
            .extract()

    private fun myWinnerStatus(contestId: Long, memberPk: Long): ExtractableResponse<Response> =
        RestAssured.given()
            .headers(createAuthHeaders(memberPk))
            .`when`()
            .get("/api/v1/contests/{contestId}/my-winner-status", contestId)
            .then()
            .extract()

    private fun winnerRows(contestId: Long): List<Pair<Long, Int>> = jdbcTemplate.query(
        "SELECT participation_id, winner_rank FROM contest_winner WHERE contest_id = ?",
        { rs, _ -> rs.getLong("participation_id") to rs.getInt("winner_rank") },
        contestId
    )

    private fun contestStatus(contestId: Long): String? =
        jdbcTemplate.queryForObject("SELECT status FROM contest WHERE id = ?", String::class.java, contestId)

    private data class Entry(val participationId: Long, val memberPk: Long)

    private companion object {
        const val RACERS = 2
        const val TIMEOUT_SECONDS = 30L
    }
}
