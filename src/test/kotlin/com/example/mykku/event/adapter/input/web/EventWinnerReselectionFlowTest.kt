package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("일반 이벤트 당첨자 지정·재지정 흐름 통합 테스트 - 내 참여 목록·당첨자 목록·내 당첨 목록의 현재 동작 (BUG-17·MAINT-72)")
class EventWinnerReselectionFlowTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String
    private lateinit var first: EventJpaEntity
    private lateinit var second: EventJpaEntity
    private lateinit var memberA: MemberJpaEntity
    private lateinit var memberB: MemberJpaEntity
    private lateinit var outsider: MemberJpaEntity

    @BeforeEach
    fun saveEndedEventsAndMembers() {
        adminSessionId = getAdminSessionId()
        repeat(SPACER_EVENT_COUNT) { eventJpaRepository.save(endedEvent("간격 이벤트")) }
        first = eventJpaRepository.save(endedEvent("첫 이벤트"))
        second = eventJpaRepository.save(endedEvent("둘째 이벤트"))
        memberA = member("winnera")
        memberB = member("winnerb")
        outsider = member("outsider")
    }

    @Test
    @DisplayName(
        "현재 동작: 일반 이벤트는 출석·응모 기록이 없어 당첨자 지정 때만 내 참여 목록에 들어가, 지정된 회원의 목록에만 그 이벤트가 " +
            "WINNER_SELECTED·WON으로 나오고 지정되지 않은 회원의 목록은 비어 있다"
    )
    fun `현재 동작 - 당첨자로 지정된 회원의 목록에만 WINNER_SELECTED와 WON으로 나온다`() {
        myEvents(memberA).hasNoEvents()

        putWinners(first, memberA, memberB)

        myEvents(memberA).hasWonEvents(first)
        myEvents(memberB).hasWonEvents(first)
        myEvents(outsider).hasNoEvents()
    }

    @Test
    @DisplayName("현재 동작: [A,B]를 [A]로 다시 지정하면 출석·응모 기록이 없는 B의 항목은 LOST로 바뀌지 않고 참여 기록과 함께 내 참여 목록에서 사라진다")
    fun `현재 동작 - 재지정에서 빠진 회원의 항목은 LOST가 아니라 목록에서 사라진다`() {
        putWinners(first, memberA, memberB)

        putWinners(first, memberA)

        myEvents(memberA).hasWonEvents(first)
        myEvents(memberB).hasNoEvents()
        assertThat(participationRow(first, memberB)).isNull()
    }

    @Test
    @DisplayName(
        "현재 동작: 빠졌다 다시 지정되면 참여 기록이 새로 생겨 다시 지정된 시각 기준으로 내 참여 목록 맨 앞에 오고, " +
            "계속 당첨자인 회원의 참여 기록과 순서는 그대로다"
    )
    fun `현재 동작 - 빠졌다 다시 지정된 이벤트는 다시 지정된 시각 기준으로 맨 앞에 온다`() {
        designateBothEventsAtFixedTimes()
        myEvents(memberB).hasWonEvents(second, first)
        val removed = participationRow(first, memberB)!!
        val kept = participationRow(first, memberA)!!

        dropAndRedesignateMemberB()

        myEvents(memberB).hasWonEvents(first, second)
        myEvents(memberA).hasWonEvents(second, first)
        assertThat(participationRow(first, memberA)).isEqualTo(kept)
        assertThat(participationRow(first, memberB)!!["id"]).isNotEqualTo(removed["id"])
    }

    @Test
    @DisplayName(
        "현재 동작: 다시 지정해도 계속 당첨자인 회원의 winnerId와 당첨 기록 시각은 그대로이고, " +
            "빠졌다 다시 지정된 회원은 새 winnerId를 받는다"
    )
    fun `현재 동작 - 계속 당첨자는 winnerId를 유지하고 다시 지정된 회원은 새 winnerId를 받는다`() {
        putWinners(first, memberA, memberB)
        val before = winnerIdsByMemberId(first)
        val keptWinner = winnerRow(first, memberA)

        dropAndRedesignateMemberB()

        val after = winnerIdsByMemberId(first)
        assertThat(after.keys).containsExactlyInAnyOrder(memberA.memberId, memberB.memberId)
        assertThat(after[memberA.memberId]).isEqualTo(before[memberA.memberId])
        assertThat(after[memberB.memberId]).isNotEqualTo(before[memberB.memberId])
        assertThat(winnerRow(first, memberA)).isEqualTo(keptWinner)
    }

    @Test
    @DisplayName(
        "현재 동작: 내 당첨 목록은 계속 당첨이면 처음 지정된 시각, 빠졌다 다시 지정되면 다시 지정된 시각 기준 최신순이다"
    )
    fun `현재 동작 - 내 당첨 목록은 계속 당첨이면 처음 지정 시각, 다시 지정되면 새 시각 기준이다`() {
        designateBothEventsAtFixedTimes()
        myAwards(memberA).hasAwardEvents(second, first)
        myAwards(memberB).hasAwardEvents(second, first)

        dropAndRedesignateMemberB()

        myAwards(memberA).hasAwardEvents(second, first)
        myAwards(memberB).hasAwardEvents(first, second)
    }

    private fun designateBothEventsAtFixedTimes() {
        putWinners(first, memberA, memberB)
        pinDesignatedAt(first, FIRST_DESIGNATED_AT)
        putWinners(second, memberA, memberB)
        pinDesignatedAt(second, SECOND_DESIGNATED_AT)
    }

    private fun dropAndRedesignateMemberB() {
        putWinners(first, memberA)
        putWinners(first, memberA, memberB)
    }

    private fun pinDesignatedAt(event: EventJpaEntity, designatedAt: LocalDateTime) {
        jdbcTemplate.update("UPDATE event_participation SET created_at = ? WHERE event_id = ?", designatedAt, event.id)
        jdbcTemplate.update("UPDATE event_winner SET created_at = ? WHERE event_id = ?", designatedAt, event.id)
    }

    private fun putWinners(event: EventJpaEntity, vararg members: MemberJpaEntity) {
        RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON)
            .body(mapOf("memberIds" to members.map { it.memberId }, "dryRun" to false))
            .`when`().put("/admin/api/v1/events/{eventId}/winners", event.id)
            .then().statusCode(200)
    }

    private fun myEvents(member: MemberJpaEntity): ValidatableResponse =
        RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().get("/api/v1/members/me/events").then().statusCode(200)

    private fun myAwards(member: MemberJpaEntity): ValidatableResponse =
        RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().get("/api/v1/events/my-awards").then().statusCode(200)

    private fun winnerIdsByMemberId(event: EventJpaEntity): Map<String?, Long> =
        RestAssured.given().`when`().get("/api/v1/events/{eventId}/winners", event.id)
            .then().statusCode(200).extract().jsonPath().getList<Map<String, Any?>>("data.winners")
            .associate { it["memberId"] as String? to (it["winnerId"] as Number).toLong() }

    private fun ValidatableResponse.hasWonEvents(vararg events: EventJpaEntity): ValidatableResponse =
        body("data.content.id", contains(*events.map { it.id!!.toInt() }.toTypedArray()))
            .body("data.content.status", contains(*Array(events.size) { "WINNER_SELECTED" }))
            .body("data.content.winnerStatus", contains(*Array(events.size) { "WON" }))
            .body("data.totalElements", equalTo(events.size))

    private fun ValidatableResponse.hasNoEvents(): ValidatableResponse =
        body("data.content", empty<Any>()).body("data.totalElements", equalTo(0))

    private fun ValidatableResponse.hasAwardEvents(vararg events: EventJpaEntity): ValidatableResponse =
        body("data.content.eventId", contains(*events.map { it.id!!.toInt() }.toTypedArray()))
            .body("data.totalElements", equalTo(events.size))

    private fun participationRow(event: EventJpaEntity, member: MemberJpaEntity): Map<String, Any?>? =
        jdbcTemplate.queryForList(SELECT_PARTICIPATION, event.id, member.id).singleOrNull()

    private fun winnerRow(event: EventJpaEntity, member: MemberJpaEntity): Map<String, Any?>? =
        jdbcTemplate.queryForList(SELECT_WINNER, event.id, member.id).singleOrNull()

    private fun endedEvent(title: String): EventJpaEntity =
        EventJpaEntity(
            title = title,
            startedAt = STARTED_AT,
            expiredAt = EXPIRED_AT,
            thumbnailUrl = "https://example.com/thumbnail.jpg"
        )

    private fun member(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = "$memberId-social")

    private companion object {
        const val SPACER_EVENT_COUNT = 10
        val STARTED_AT: LocalDateTime = LocalDateTime.of(2020, 1, 1, 0, 0)
        val EXPIRED_AT: LocalDateTime = LocalDateTime.of(2020, 1, 31, 23, 59, 59)
        val FIRST_DESIGNATED_AT: LocalDateTime = LocalDateTime.of(2001, 1, 1, 10, 0)
        val SECOND_DESIGNATED_AT: LocalDateTime = LocalDateTime.of(2001, 1, 1, 11, 0)
        const val SELECT_PARTICIPATION =
            "SELECT id, created_at FROM event_participation WHERE event_id = ? AND member_id = ?"
        const val SELECT_WINNER =
            "SELECT w.id, w.created_at FROM event_winner w JOIN event_participation p ON p.id = w.participation_id " +
                "WHERE w.event_id = ? AND p.member_id = ?"
    }
}
