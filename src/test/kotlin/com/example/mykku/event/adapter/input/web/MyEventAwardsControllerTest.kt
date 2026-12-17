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
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("내 당첨 이벤트 목록(my-awards) 통합 테스트")
class MyEventAwardsControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var eventParticipationJpaRepository: EventParticipationJpaRepository

    @Autowired
    private lateinit var eventWinnerJpaRepository: EventWinnerJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("내 당첨 이벤트 목록 조회 - 같은 이벤트·다른 이벤트의 다른 회원 당첨은 빼고 내 당첨만 당첨 기록 생성 시각 최신순으로 준다")
    fun `getMyAwardEvents - 다른 회원의 당첨은 빼고 내 당첨 이벤트만 당첨 시각 최신순으로 반환한다`() {
        val awards = createMixedAwards()

        requestMyAwards(awards.me, page = 0, size = 20)
            .statusCode(200)
            .body("data.content.eventId", contains(*idsOf(awards.myEventsLatestFirst)))
            .body("data.content.eventTitle", contains(*awards.myEventsLatestFirst.map { it.title }.toTypedArray()))
            .body("data.size", equalTo(20))
            .body("data.totalElements", equalTo(3))
        requestMyAwards(awards.other, page = 0, size = 20)
            .statusCode(200)
            .body("data.content.eventId", contains(*idsOf(awards.otherEventsLatestFirst)))
            .body("data.totalElements", equalTo(2))
    }

    @Test
    @DisplayName("내 당첨 이벤트 목록 조회 - size=1이면 page 0·1·2에 최신순으로 한 건씩 나오고 페이지 정보는 내 당첨 3건 기준이다")
    fun `getMyAwardEvents - size 1로 나눈 페이지마다 한 건과 page·size·totalElements·totalPages·isLast`() {
        val awards = createMixedAwards()

        awards.myEventsLatestFirst.forEachIndexed { page, event ->
            requestMyAwards(awards.me, page = page, size = 1)
                .statusCode(200)
                .body("data.content.eventId", contains(event.id!!.toInt()))
                .body("data.page", equalTo(page))
                .body("data.size", equalTo(1))
                .body("data.totalElements", equalTo(3))
                .body("data.totalPages", equalTo(3))
                .body("data.isLast", equalTo(page == 2))
        }
    }

    private fun createMixedAwards(): MixedAwards {
        val other = createOtherMember()
        val me = createAndSaveMember()
        saveEndedEvent("당첨자를 아직 뽑지 않은 이벤트", EventStatusType.ACTIVE)
        val events = (1..4).map { saveEndedEvent("당첨 이벤트$it") }
        val otherShared = saveWinner(other, events[0])
        val mineShared = saveWinner(me, events[0])
        val mineOldest = saveWinner(me, events[1])
        val otherOnly = saveWinner(other, events[3])
        val mineLatest = saveWinner(me, events[2])
        setWonAt(listOf(otherShared to 5L, mineShared to 2L, mineOldest to 1L, otherOnly to 3L, mineLatest to 4L))
        return MixedAwards(me, other, listOf(events[2], events[0], events[1]), listOf(events[0], events[3]))
    }

    private fun createOtherMember(): MemberJpaEntity {
        return createAndSaveMember(
            memberId = "othermember",
            nickname = "다른유저",
            email = "other@example.com",
            socialId = "67890"
        )
    }

    private fun saveEndedEvent(
        title: String,
        status: EventStatusType = EventStatusType.WINNER_SELECTED
    ): EventJpaEntity {
        return eventJpaRepository.save(
            EventJpaEntity(
                title = title,
                startedAt = LocalDateTime.of(2026, 1, 1, 0, 0),
                expiredAt = LocalDateTime.of(2026, 1, 31, 23, 59, 59),
                status = status,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
    }

    private fun saveWinner(member: MemberJpaEntity, event: EventJpaEntity): EventWinnerJpaEntity {
        val participation = eventParticipationJpaRepository.save(
            EventParticipationJpaEntity(memberId = member.id, event = event)
        )
        return eventWinnerJpaRepository.save(EventWinnerJpaEntity(event = event, participation = participation))
    }

    private fun setWonAt(winners: List<Pair<EventWinnerJpaEntity, Long>>) {
        val updatedRows = winners.map { (winner, hours) ->
            jdbcTemplate.update(UPDATE_WON_AT, BASE_TIME.plusHours(hours), winner.id)
        }
        assertThat(updatedRows).containsOnly(1)
    }

    private fun requestMyAwards(member: MemberJpaEntity, page: Int, size: Int): ValidatableResponse {
        return RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .queryParam("page", page)
            .queryParam("size", size)
        .`when`()
            .get("/api/v1/events/my-awards")
        .then()
    }

    private fun idsOf(events: List<EventJpaEntity>): Array<Int> = events.map { it.id!!.toInt() }.toTypedArray()

    private data class MixedAwards(
        val me: MemberJpaEntity,
        val other: MemberJpaEntity,
        val myEventsLatestFirst: List<EventJpaEntity>,
        val otherEventsLatestFirst: List<EventJpaEntity>
    )

    private companion object {
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 2, 1, 9, 0)
        const val UPDATE_WON_AT = "UPDATE event_winner SET created_at = ? WHERE id = ?"
    }
}
