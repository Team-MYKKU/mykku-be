package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.util.KstTime
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.Clock
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

@DisplayName("내가 참여한 이벤트 목록 - 출석·응모·당첨 기록을 합친 목록 통합 테스트")
class MemberEventParticipationSourcesControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var clock: Clock

    @BeforeEach
    fun separateEventIdsFromMemberPks() {
        repeat(SPACER_EVENT_COUNT) { saveInProgressEvent(EventType.GENERAL) }
    }

    @Test
    @DisplayName("출석만 한 회원의 목록에 그 출석체크 이벤트가 한 건, 진행 중이라 ACTIVE·PENDING으로 나온다")
    fun `출석만 한 회원`() {
        val member = member("attender")
        val event = saveInProgressEvent(EventType.ATTENDANCE)

        attend(event, member)

        assertThat(myEvents(member)).isEqualTo(onePage(item(event, status = "ACTIVE", winnerStatus = "PENDING")))
    }

    @Test
    @DisplayName("응모만 한 회원의 목록에 그 응모 이벤트가 한 건, 진행 중이라 ACTIVE·PENDING으로 나온다")
    fun `응모만 한 회원`() {
        val member = member("entrant")
        val event = saveInProgressEvent(EventType.ENTRY)

        enter(event, member)

        assertThat(myEvents(member)).isEqualTo(onePage(item(event, status = "ACTIVE", winnerStatus = "PENDING")))
    }

    private fun saveInProgressEvent(type: EventType): EventJpaEntity {
        val now = KstTime.now(clock).truncatedTo(ChronoUnit.SECONDS)
        return eventJpaRepository.save(
            EventJpaEntity(
                title = "${type.name} 이벤트",
                startedAt = now.minusDays(2),
                expiredAt = now.plusDays(1),
                thumbnailUrl = "https://example.com/${type.name.lowercase()}.jpg",
                type = type,
                googleFormUrl = FORM_URL.takeIf { type == EventType.GOOGLE_FORM }
            )
        )
    }

    private fun member(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = "$memberId-social")

    private fun attend(event: EventJpaEntity, member: MemberJpaEntity) {
        RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().post("/api/v1/events/{eventId}/attendance", event.id)
            .then().statusCode(200)
    }

    private fun enter(event: EventJpaEntity, member: MemberJpaEntity) {
        RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().post("/api/v1/events/{eventId}/entry", event.id)
            .then().statusCode(200)
    }

    private fun myEvents(member: MemberJpaEntity): Map<String, Any?> =
        RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().get("/api/v1/members/me/events")
            .then().statusCode(200)
            .extract().jsonPath().getMap("data")

    private fun item(event: EventJpaEntity, status: String, winnerStatus: String): Map<String, Any?> = mapOf(
        "id" to event.id!!.toInt(),
        "title" to event.title,
        "startedAt" to RESPONSE_TIME.format(event.startedAt),
        "expiredAt" to RESPONSE_TIME.format(event.expiredAt),
        "status" to status,
        "thumbnailUrl" to event.thumbnailUrl,
        "winnerStatus" to winnerStatus
    )

    private fun onePage(vararg items: Map<String, Any?>): Map<String, Any?> = mapOf(
        "content" to items.toList(),
        "page" to 0,
        "size" to 20,
        "totalElements" to items.size,
        "totalPages" to 1,
        "isLast" to true
    )

    private companion object {
        const val SPACER_EVENT_COUNT = 10
        const val FORM_URL = "https://docs.google.com/forms/d/e/1FAIpQLSc_example/viewform"
        val RESPONSE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
    }
}
