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
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("EventController 상세 조회 통합 테스트")
class EventDetailControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var eventParticipationJpaRepository: EventParticipationJpaRepository

    @Autowired
    private lateinit var eventWinnerJpaRepository: EventWinnerJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("이벤트 상세 조회 - 당첨자 발표가 끝난 이벤트에서 본인이 당첨됐으면 isWinner가 true다")
    fun `getEventDetail - 본인이 당첨된 이벤트는 isWinner가 true다`() {
        saveMember("padding")
        val me = saveMember("me")
        val event = saveEvent(EventStatusType.WINNER_SELECTED, PAST)
        val winner = saveWinner(event, me)
        assertThat(me.id).describedAs("회원 PK가 이벤트·참여·당첨 id와 같으면 다른 id로 찾는 조회를 잡지 못한다")
            .isNotIn(event.id, winner.participation.id, winner.id)

        getDetail(me, event)
            .body("data.status", equalTo("WINNER_SELECTED"))
            .body("data.isWinner", equalTo(true))
    }

    @Test
    @DisplayName("이벤트 상세 조회 - 같은 이벤트에서 다른 회원만 당첨됐으면 isWinner가 false다(당첨 회원은 true)")
    fun `getEventDetail - 다른 회원만 당첨된 이벤트는 isWinner가 false다`() {
        val winnerMember = saveMember("winner")
        val me = saveMember("me")
        val event = saveEvent(EventStatusType.WINNER_SELECTED, PAST)
        saveWinner(event, winnerMember)

        getDetail(me, event)
            .body("data.status", equalTo("WINNER_SELECTED"))
            .body("data.isWinner", equalTo(false))
        getDetail(winnerMember, event).body("data.isWinner", equalTo(true))
    }

    @Test
    @DisplayName("이벤트 상세 조회 - 다른 이벤트에서만 당첨된 회원은 이 이벤트의 isWinner가 false다(당첨된 이벤트에서만 true)")
    fun `getEventDetail - 다른 이벤트의 당첨은 이 이벤트의 isWinner에 들어가지 않는다`() {
        saveMember("padding")
        val me = saveMember("me")
        val wonByMe = saveEvent(EventStatusType.WINNER_SELECTED, PAST)
        saveWinner(wonByMe, me)
        val notAnnounced = saveEvent(EventStatusType.ACTIVE, FUTURE)
        val wonByOther = saveEvent(EventStatusType.WINNER_SELECTED, PAST)
        saveWinner(wonByOther, saveMember("other"))

        getDetail(me, notAnnounced).body("data.isWinner", equalTo(false))
        getDetail(me, wonByOther).body("data.isWinner", equalTo(false))
        getDetail(me, wonByMe).body("data.isWinner", equalTo(true))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(value = EventStatusType::class, names = ["ACTIVE", "EXPIRED"])
    @DisplayName("이벤트 상세 조회 - 당첨자 발표 전(당첨 행 없음)에는 진행 중이든 종료됐든 isWinner가 false다")
    fun `getEventDetail - 당첨 행이 없는 발표 전 이벤트는 isWinner가 false다`(expectedStatus: EventStatusType) {
        val me = saveMember("me")
        val event = saveEvent(EventStatusType.ACTIVE, if (expectedStatus == EventStatusType.EXPIRED) PAST else FUTURE)

        getDetail(me, event)
            .body("data.status", equalTo(expectedStatus.name))
            .body("data.isWinner", equalTo(false))
    }

    @Test
    @DisplayName(
        "이벤트 상세 조회 - 현재 동작(지금 API 쓰기 경로로는 생기지 않는 상태): " +
            "저장 순서가 orderIndex 역순이어도 images는 orderIndex 오름차순이고 썸네일·다른 이벤트 이미지는 들어가지 않는다"
    )
    fun `getEventDetail - 현재 동작 - 지금 API 쓰기 경로로는 생기지 않는 상태 - images는 orderIndex 오름차순이다`() {
        val me = saveMember("me")
        val event = saveEvent(EventStatusType.ACTIVE, FUTURE)
        val otherEvent = saveEvent(EventStatusType.ACTIVE, FUTURE)
        insertImage(event, "second.jpg", 1)
        insertImage(otherEvent, "other.jpg", 0)
        insertImage(event, "first.jpg", 0)

        getDetail(me, event)
            .body("data.thumbnailUrl", equalTo(THUMBNAIL_URL))
            .body("data.images.orderIndex", contains(0, 1))
            .body("data.images.url", contains(imageUrl("first.jpg"), imageUrl("second.jpg")))
    }

    private fun getDetail(member: MemberJpaEntity, event: EventJpaEntity): ValidatableResponse {
        return RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .get("/api/v1/events/{eventId}", event.id)
            .then()
            .statusCode(200)
    }

    private fun saveMember(name: String): MemberJpaEntity {
        return createAndSaveMember(
            memberId = name,
            nickname = name,
            email = "$name@example.com",
            socialId = "$name-social"
        )
    }

    private fun saveEvent(status: EventStatusType, expiredAt: LocalDateTime): EventJpaEntity {
        return eventJpaRepository.save(
            EventJpaEntity(
                title = "상세 조회 이벤트",
                startedAt = LocalDateTime.of(2020, 1, 1, 0, 0),
                expiredAt = expiredAt,
                status = status,
                thumbnailUrl = THUMBNAIL_URL
            )
        )
    }

    private fun saveWinner(event: EventJpaEntity, member: MemberJpaEntity): EventWinnerJpaEntity {
        val participation = eventParticipationJpaRepository.save(
            EventParticipationJpaEntity(memberId = member.id, event = event)
        )
        return eventWinnerJpaRepository.save(EventWinnerJpaEntity(event = event, participation = participation))
    }

    private fun insertImage(event: EventJpaEntity, name: String, orderIndex: Int) {
        jdbcTemplate.update(
            "INSERT INTO event_image (url, order_index, event_id, created_at, updated_at) " +
                "VALUES (?, ?, ?, NOW(6), NOW(6))",
            imageUrl(name),
            orderIndex,
            event.id
        )
    }

    private fun imageUrl(name: String): String = "https://test-bucket.s3.amazonaws.com/event-images/$name"

    companion object {
        private const val THUMBNAIL_URL = "https://test-bucket.s3.amazonaws.com/event-images/thumbnail.jpg"
        private val PAST: LocalDateTime = LocalDateTime.of(2020, 1, 31, 23, 59, 59)
        private val FUTURE: LocalDateTime = LocalDateTime.of(2099, 12, 31, 23, 59, 59)
    }
}
