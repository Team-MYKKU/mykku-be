package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.util.KstTime
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Clock

@DisplayName("응모자가 있는 응모 이벤트의 당첨자 선정 흐름 통합 테스트(명세 8.4)")
class EventEntryWinnerFlowTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var clock: Clock

    private lateinit var event: EventJpaEntity
    private lateinit var winnerA: MemberJpaEntity
    private lateinit var winnerB: MemberJpaEntity
    private lateinit var loserC: MemberJpaEntity

    @BeforeEach
    fun enterAndEnd() {
        createAndSaveMember(memberId = "idspacer", email = "idspacer@example.com", socialId = "idspacer-social")
        event = saveInProgressEntryEvent()
        winnerA = member("winnera")
        winnerB = member("winnerb")
        loserC = member("loserc")
        listOf(winnerA, winnerB, loserC).forEach { enter(it).statusCode(200) }
        endEvent()
    }

    @Test
    @DisplayName("응모자 일부를 기존 당첨자 API로 정하면 당첨자는 내 참여 목록에 WON으로, 뽑히지 않은 응모자는 LOST로 나온다")
    fun `당첨자와 낙첨 응모자의 내 참여 목록`() {
        putWinners("winnera", "winnerb").statusCode(200)

        myParticipations(winnerA).body("data.content.id", contains(event.id!!.toInt()))
            .body("data.content.winnerStatus", contains("WON"))
        myParticipations(winnerB).body("data.content.winnerStatus", contains("WON"))
        myParticipations(loserC).body("data.totalElements", equalTo(1))
            .body("data.content.id", contains(event.id!!.toInt()))
            .body("data.content.winnerStatus", contains("LOST"))
        assertThat(entrants()).containsExactlyInAnyOrder(winnerA.id, winnerB.id, loserC.id)
    }

    @Test
    @DisplayName("당첨자 목록·내 당첨 목록·내 당첨 여부는 당첨자만 담고, 응모 행 수는 그대로다")
    fun `당첨자 목록과 내 당첨`() {
        putWinners("winnera", "winnerb").statusCode(200)

        winners().body("data.winners.memberId", containsInAnyOrder("winnera", "winnerb"))
        myAwards(winnerA).body("data.content.eventId", contains(event.id!!.toInt()))
        myAwards(loserC).body("data.content", empty<Any>())
        myWinnerStatus(winnerA).body("data.isWinner", equalTo(true))
        myWinnerStatus(loserC).body("data.isWinner", equalTo(false))
        assertThat(entrants()).containsExactlyInAnyOrder(winnerA.id, winnerB.id, loserC.id)
    }

    @Test
    @DisplayName("당첨자를 다시 고르면 빠진 당첨자의 참여·당첨만 지워지고 응모 행은 그대로 남아, 빠진 당첨자는 내 참여 목록에 LOST로 남는다(D17)")
    fun `당첨자 다시 고르기`() {
        putWinners("winnera", "winnerb").statusCode(200)

        putWinners("winnera").statusCode(200).body("data.removedCount", equalTo(1))

        winners().body("data.winners.memberId", contains("winnera"))
        myParticipations(winnerB).body("data.totalElements", equalTo(1))
            .body("data.content.winnerStatus", contains("LOST"))
        assertThat(entrants()).containsExactlyInAnyOrder(winnerA.id, winnerB.id, loserC.id)
    }

    @Test
    @DisplayName("응모하지 않은 회원도 v1에서는 당첨자로 저장되고, 응모 행은 생기지 않으며 내 이벤트 상태는 미응모·당첨 여부는 당첨이다(D18)")
    fun `응모하지 않은 회원의 당첨`() {
        val outsider = member("outsider")

        putWinners("winnera", "outsider").statusCode(200)

        winners().body("data.winners.memberId", containsInAnyOrder("winnera", "outsider"))
        myWinnerStatus(outsider).body("data.isWinner", equalTo(true))
        myStatus(outsider).body("data.entry.hasEntered", equalTo(false))
        assertThat(entrants()).containsExactlyInAnyOrder(winnerA.id, winnerB.id, loserC.id)
    }

    @Test
    @DisplayName("당첨자 발표 공지는 응모 이벤트에서도 기존처럼 저장하고 조회한다")
    fun `당첨자 발표 공지`() {
        putWinners("winnera").statusCode(200)
        val announcement = mapOf("title" to "응모 당첨 발표", "content" to "축하합니다", "announcedAt" to "2026-12-01")

        RestAssured.given().sessionId(getAdminSessionId()).contentType(ContentType.JSON).body(announcement)
            .`when`().put("/admin/api/v1/events/{eventId}/winner-announcement", event.id)
            .then().statusCode(200)

        RestAssured.given().`when`().get("/api/v1/events/{eventId}/winner-announcement", event.id)
            .then().statusCode(200).body("data.title", equalTo("응모 당첨 발표")).body("data.content", equalTo("축하합니다"))
    }

    @Test
    @DisplayName("당첨자를 정한 뒤에도 당첨자·낙첨 응모자 모두 내 이벤트 상태가 응모함이고 종료돼 응모할 수 없다")
    fun `당첨 뒤 내 이벤트 상태`() {
        putWinners("winnera").statusCode(200)

        listOf(winnerA, loserC).forEach {
            myStatus(it).body("data.isInProgress", equalTo(false))
                .body("data.entry.hasEntered", equalTo(true))
                .body("data.entry.isEnterable", equalTo(false))
        }
    }

    private fun saveInProgressEntryEvent(): EventJpaEntity {
        val now = KstTime.now(clock)
        return eventJpaRepository.save(
            EventJpaEntity(
                title = "응모 이벤트",
                startedAt = now.minusDays(2),
                expiredAt = now.plusDays(1),
                thumbnailUrl = "https://example.com/thumbnail.jpg",
                type = EventType.ENTRY
            )
        )
    }

    private fun endEvent() {
        val ended = KstTime.now(clock).minusDays(1)
        jdbcTemplate.update("UPDATE event SET expired_at = ? WHERE id = ?", ended, event.id)
    }

    private fun member(memberId: String): MemberJpaEntity {
        return createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = "$memberId-social")
    }

    private fun enter(member: MemberJpaEntity): ValidatableResponse {
        return RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().post("/api/v1/events/{eventId}/entry", event.id).then()
    }

    private fun putWinners(vararg memberIds: String): ValidatableResponse {
        return RestAssured.given().sessionId(getAdminSessionId()).contentType(ContentType.JSON)
            .body(mapOf("memberIds" to memberIds.toList(), "dryRun" to false))
            .`when`().put("/admin/api/v1/events/{eventId}/winners", event.id).then()
    }

    private fun myParticipations(member: MemberJpaEntity): ValidatableResponse {
        return RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().get("/api/v1/members/me/events").then().statusCode(200)
    }

    private fun myAwards(member: MemberJpaEntity): ValidatableResponse {
        return RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().get("/api/v1/events/my-awards").then().statusCode(200)
    }

    private fun myWinnerStatus(member: MemberJpaEntity): ValidatableResponse {
        return RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().get("/api/v1/events/{eventId}/my-winner-status", event.id).then().statusCode(200)
    }

    private fun myStatus(member: MemberJpaEntity): ValidatableResponse {
        return RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().get("/api/v1/events/{eventId}/my-status", event.id).then().statusCode(200)
    }

    private fun winners(): ValidatableResponse {
        return RestAssured.given().`when`().get("/api/v1/events/{eventId}/winners", event.id).then().statusCode(200)
    }

    private fun entrants(): List<Long> {
        return jdbcTemplate.queryForList(
            "SELECT member_id FROM event_entry WHERE event_id = ?",
            Long::class.javaObjectType,
            event.id
        ).requireNoNulls()
    }
}
