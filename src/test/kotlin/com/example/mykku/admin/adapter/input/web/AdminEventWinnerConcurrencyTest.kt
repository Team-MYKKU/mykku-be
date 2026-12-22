package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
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

@DisplayName("어드민 이벤트 당첨자 저장 경합 - 이벤트 행 잠금으로 차례로 처리해 둘 다 200이고 최종 당첨자는 늦은 요청의 목록이다 (BUG-47)")
class AdminEventWinnerConcurrencyTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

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
    fun `이미 선정한 이벤트에 서로 다른 회원을 더하는 재지정이 겹치면 둘 다 200이고 최종 당첨자는 늦은 요청의 목록이다`() {
        val eventId = saveEndedEvent()
        val (kept, early, late) = listOf("kept", "early", "late").map { member(it) }
        assertThat(putWinners(eventId, kept).statusCode()).isEqualTo(200)

        val (first, second) = raceParkedOnMember(early, eventId, listOf(kept, early), listOf(kept, late))

        assertThat(listOf(first.statusCode(), second.statusCode())).containsOnly(200)
        assertThat(winnerMemberPks(eventId)).containsExactlyInAnyOrder(kept.id, late.id)
        assertThat(counts(second)).containsExactly(1, 1, 1)
    }

    @Test
    fun `같은 당첨자를 빼는 재지정 둘이 겹쳐도 둘 다 200이고 최종 당첨자는 늦은 요청의 목록이다`() {
        val eventId = saveEndedEvent()
        val (removed, early, late) = listOf("removed", "early", "late").map { member(it) }
        assertThat(putWinners(eventId, removed).statusCode()).isEqualTo(200)

        val (first, second) = raceParkedOnMember(early, eventId, listOf(early), listOf(late))

        assertThat(listOf(first.statusCode(), second.statusCode())).containsOnly(200)
        assertThat(winnerMemberPks(eventId)).containsExactly(late.id)
        assertThat(counts(second)).containsExactly(1, 0, 1)
    }

    @Test
    fun `당첨자가 없는 이벤트의 첫 지정이 겹쳐도 둘 다 200이고 최종 당첨자는 늦은 요청의 목록이다`() {
        val eventId = saveEndedEvent()
        val (early, late) = listOf("early", "late").map { member(it) }

        val (first, second) = raceParkedOnMember(early, eventId, listOf(early), listOf(late))

        assertThat(listOf(first.statusCode(), second.statusCode())).containsOnly(200)
        assertThat(winnerMemberPks(eventId)).containsExactly(late.id)
        assertThat(eventStatus(eventId)).isEqualTo(EventStatusType.WINNER_SELECTED.name)
    }

    @Test
    fun `미리 보기(dryRun)는 이벤트 행을 잠그지 않아 다른 저장이 행을 잡고 있어도 기다리지 않고 200이다`() {
        val eventId = saveEndedEvent()
        val winner = member("winner")

        val preview = RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("event", eventId)
            val request = executor.submit(Callable { putWinners(eventId, winner, dryRun = true) })
            request.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

        assertThat(preview.statusCode()).isEqualTo(200)
        assertThat(winnerMemberPks(eventId)).isEmpty()
    }

    private fun raceParkedOnMember(
        parked: MemberJpaEntity,
        eventId: Long,
        earlyWinners: List<MemberJpaEntity>,
        lateWinners: List<MemberJpaEntity>
    ): Pair<ExtractableResponse<Response>, ExtractableResponse<Response>> =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("member", parked.id)
            val early = executor.submit(Callable { putWinners(eventId, *earlyWinners.toTypedArray()) })
            lockWaits.awaitRowLockWaits(1)
            val late = executor.submit(Callable { putWinners(eventId, *lateWinners.toTypedArray()) })
            lockWaits.awaitRowLockWaitsOrDone(RACERS, late)
            blocker.commit()
            early.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to late.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

    private fun saveEndedEvent(): Long = eventJpaRepository.save(
        EventJpaEntity(
            title = "경합 이벤트",
            startedAt = LocalDateTime.now().minusDays(10),
            expiredAt = LocalDateTime.now().minusDays(1),
            thumbnailUrl = "https://example.com/event.jpg"
        )
    ).id!!

    private fun member(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = "$memberId-social")

    private fun putWinners(
        eventId: Long,
        vararg winners: MemberJpaEntity,
        dryRun: Boolean = false
    ): ExtractableResponse<Response> =
        RestAssured.given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(mapOf("memberIds" to winners.map { it.memberId }, "dryRun" to dryRun))
            .`when`()
            .put("/admin/api/v1/events/{eventId}/winners", eventId)
            .then()
            .extract()

    private fun counts(response: ExtractableResponse<Response>): List<Int> =
        listOf("addedCount", "keptCount", "removedCount").map { response.path<Int>("data.$it") }

    private fun winnerMemberPks(eventId: Long): List<Long?> = jdbcTemplate.queryForList(
        "SELECT p.member_id FROM event_winner w JOIN event_participation p ON p.id = w.participation_id " +
            "WHERE w.event_id = ?",
        Long::class.java,
        eventId
    )

    private fun eventStatus(eventId: Long): String? =
        jdbcTemplate.queryForObject("SELECT status FROM event WHERE id = ?", String::class.java, eventId)

    private companion object {
        const val RACERS = 2
        const val TIMEOUT_SECONDS = 30L
    }
}
