package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventParticipationJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventWinnerJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventParticipationJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventWinnerJpaRepository
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.util.Jackson2Mappers
import io.restassured.RestAssured
import io.restassured.http.ContentType
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("EventWinnerController 탈퇴·프로필 미완료 당첨자 통합 테스트")
class EventWinnersWithdrawnMemberControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var eventParticipationJpaRepository: EventParticipationJpaRepository

    @Autowired
    private lateinit var eventWinnerJpaRepository: EventWinnerJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var event: EventJpaEntity

    @BeforeEach
    fun setUp() {
        saveMember("padding")
        saveMember("padding2")
        val otherEvent = saveSelectedEvent("다른 당첨 발표 이벤트")
        saveWinnersInReverseOrder(otherEvent, saveMember("other1"), saveMember("other2"))
        event = saveSelectedEvent("당첨 발표 이벤트")
    }

    @Test
    @DisplayName("당첨자 목록 조회 - 2명 중 1명이 탈퇴해도 비회원 조회는 200에 2명이고, 탈퇴 항목만 memberId·nickname null, profileImage 빈 문자열이다")
    fun `getEventWinners - 탈퇴 당첨자는 memberId·nickname null, profileImage 빈 문자열이고 남은 당첨자는 저장값이다`() {
        val alive = saveMember("alive")
        val gone = saveMember("gone")
        val (aliveWinnerId, goneWinnerId) = saveWinnersInReverseOrder(event, alive, gone)

        withdraw(gone)

        val winners = getWinnersById()
        assertThat(winners).containsOnlyKeys(aliveWinnerId, goneWinnerId)
        assertWinnerItem(winners[aliveWinnerId], "alive", nicknameOf("alive"), profileImageOf("alive"))
        assertWinnerItem(winners[goneWinnerId], null, null, "")
    }

    @Test
    @DisplayName("당첨자 목록 조회 - 당첨자가 모두 탈퇴해도 200이고, 모든 항목이 memberId·nickname null, profileImage 빈 문자열이다")
    fun `getEventWinners - 당첨자 전원 탈퇴도 200이고 모든 항목이 null·null·빈 문자열이다`() {
        val first = saveMember("first")
        val second = saveMember("second")
        val winnerIds = saveWinnersInReverseOrder(event, first, second)

        withdraw(first)
        withdraw(second)

        val winners = getWinnersById()
        assertThat(winners).containsOnlyKeys(winnerIds)
        winnerIds.forEach { assertWinnerItem(winners[it], null, null, "") }
    }

    @Test
    @DisplayName("당첨자 목록 조회 - 탈퇴한 당첨자 항목도 acceptanceSpeech를 준다: 탈퇴 전에 등록한 소감은 그대로이고, 등록하지 않았으면 빈 문자열이다")
    fun `getEventWinners - 탈퇴 당첨자의 소감은 탈퇴 전 값 그대로이고 등록하지 않았으면 빈 문자열이다`() {
        val spoke = saveMember("spoke")
        val silent = saveMember("silent")
        val (spokeWinnerId, silentWinnerId) = saveWinnersInReverseOrder(event, spoke, silent)
        registerSpeech(spokeWinnerId, spoke, "탈퇴 전 소감")

        withdraw(spoke)
        withdraw(silent)

        val winners = getWinnersById()
        listOf(spokeWinnerId, silentWinnerId).forEach { assertWinnerItem(winners[it], null, null, "") }
        assertThat(winners[spokeWinnerId]).containsEntry("acceptanceSpeech", "탈퇴 전 소감")
        assertThat(winners[silentWinnerId]).containsEntry("acceptanceSpeech", "")
    }

    @Test
    @DisplayName("당첨자 목록 조회 - 현재 동작(지금 API 쓰기 경로로는 생기지 않는 상태): 프로필 미완료 당첨자는 memberId·nickname null, profileImage 저장값")
    fun `getEventWinners - 현재 동작 - 지금 API 쓰기 경로로는 생기지 않는 상태 - 프로필 미완료 당첨자는 저장 이미지를 준다`() {
        val alive = saveMember("alive")
        val incomplete = saveProfileIncompleteMember()
        val (aliveWinnerId, incompleteWinnerId) = saveWinnersInReverseOrder(event, alive, incomplete)

        val winners = getWinnersById()
        assertThat(winners).containsOnlyKeys(aliveWinnerId, incompleteWinnerId)
        assertWinnerItem(winners[aliveWinnerId], "alive", nicknameOf("alive"), profileImageOf("alive"))
        assertWinnerItem(winners[incompleteWinnerId], null, null, INCOMPLETE_PROFILE_IMAGE)
    }

    private fun getWinnersById(): Map<Long, Map<String, Any?>> {
        val winners = RestAssured.given()
            .`when`()
            .get("/api/v1/events/{eventId}/winners", event.id)
            .then()
            .statusCode(200)
            .body("data.eventId", equalTo(event.id!!.toInt()))
            .extract()
            .jsonPath()
            .getList<Map<String, Any?>>("data.winners")
        val byWinnerId = winners.associateBy { (it["winnerId"] as Number).toLong() }
        assertThat(byWinnerId).`as`("winnerId 중복 없음").hasSameSizeAs(winners)
        return byWinnerId
    }

    private fun registerSpeech(winnerId: Long, member: MemberJpaEntity, speech: String) {
        RestAssured.given().headers(createAuthHeaders(member.id)).contentType(ContentType.JSON)
            .body(Jackson2Mappers.PLAIN.writeValueAsBytes(mapOf("acceptanceSpeech" to speech)))
            .`when`().patch("/api/v1/events/winners/{winnerId}/acceptance-speech", winnerId)
            .then().statusCode(200)
    }

    private fun assertWinnerItem(item: Map<String, Any?>?, memberId: String?, nickname: String?, profileImage: String) {
        assertThat(item)
            .containsEntry("memberId", memberId)
            .containsEntry("nickname", nickname)
            .containsEntry("profileImage", profileImage)
    }

    private fun saveSelectedEvent(title: String): EventJpaEntity {
        return eventJpaRepository.save(
            EventJpaEntity(
                title = title,
                startedAt = LocalDateTime.of(2025, 1, 1, 0, 0),
                expiredAt = LocalDateTime.of(2025, 1, 31, 0, 0),
                status = EventStatusType.WINNER_SELECTED,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
    }

    private fun saveWinnersInReverseOrder(target: EventJpaEntity, vararg members: MemberJpaEntity): List<Long> {
        val participations = members.map {
            eventParticipationJpaRepository.save(EventParticipationJpaEntity(memberId = it.id, event = target))
        }
        val winnerIds = participations.reversed()
            .map { eventWinnerJpaRepository.save(EventWinnerJpaEntity(event = target, participation = it)).id!! }
        assertThat(overlappingIdCount()).`as`("당첨·참여·회원 id가 겹치면 id를 잘못 이은 조회를 잡지 못한다").isZero()
        return winnerIds.reversed()
    }

    private fun overlappingIdCount(): Int {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM event_winner w JOIN event_participation p ON p.id = w.participation_id " +
                "WHERE w.id = p.id OR p.id = p.member_id OR w.id = p.member_id",
            Int::class.java
        )!!
    }

    private fun saveMember(name: String): MemberJpaEntity {
        return createAndSaveMember(
            memberId = name,
            nickname = nicknameOf(name),
            email = "$name@example.com",
            socialId = "$name-social",
            profileImage = profileImageOf(name)
        )
    }

    private fun saveProfileIncompleteMember(): MemberJpaEntity {
        return memberJpaRepository.save(
            MemberJpaEntity(
                memberId = null,
                nickname = null,
                email = "incomplete@example.com",
                socialId = "incomplete-social",
                provider = SocialProvider.GOOGLE,
                profileImage = INCOMPLETE_PROFILE_IMAGE
            )
        )
    }

    private fun nicknameOf(name: String): String = "${name}님"

    private fun profileImageOf(name: String): String = "https://example.com/profile/$name.png"

    companion object {
        private const val INCOMPLETE_PROFILE_IMAGE = "https://example.com/profile/incomplete.png"
    }
}
