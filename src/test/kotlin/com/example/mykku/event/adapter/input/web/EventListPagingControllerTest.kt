package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventStatusType
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("이벤트 목록·내 당첨 목록의 기본 필터와 페이지 파라미터 통합 테스트")
class EventListPagingControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("이벤트 목록 조회 - status를 생략하면 ACTIVE라 종료된 이벤트(발표 완료 포함)는 content와 totalElements에서 빠진다")
    fun `getEvents - status 기본값 ACTIVE는 종료된 이벤트를 content와 totalElements에서 뺀다`() {
        val member = createAndSaveMember()
        val newer = saveEvent(LocalDateTime.now().plusDays(30), EventStatusType.ACTIVE, createdHour = 2)
        saveEvent(LocalDateTime.now().minusDays(1), EventStatusType.ACTIVE, createdHour = 4)
        saveEvent(LocalDateTime.now().minusDays(2), EventStatusType.WINNER_SELECTED, createdHour = 3)
        val older = saveEvent(LocalDateTime.now().plusDays(30), EventStatusType.ACTIVE, createdHour = 1)

        getWithToken("/api/v1/events", member.id)
            .statusCode(200)
            .body("data.content.id", contains(newer.id!!.toInt(), older.id!!.toInt()))
            .body("data.content.status", contains("ACTIVE", "ACTIVE"))
            .body("data.totalElements", equalTo(2))
    }

    private fun getWithToken(uri: String, memberPk: Long): ValidatableResponse {
        return RestAssured.given()
            .header("Authorization", getBearerToken(memberPk))
            .`when`()
            .get(uri)
            .then()
    }

    private fun saveEvent(expiredAt: LocalDateTime, status: EventStatusType, createdHour: Long): EventJpaEntity {
        val event = eventJpaRepository.save(
            EventJpaEntity(
                title = "목록 이벤트",
                startedAt = LocalDateTime.now().minusDays(10),
                expiredAt = expiredAt,
                status = status,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
        jdbcTemplate.update(UPDATE_CREATED_AT, BASE_CREATED_AT.plusHours(createdHour), event.id)
        return event
    }

    private companion object {
        val BASE_CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        const val UPDATE_CREATED_AT = "UPDATE event SET created_at = ? WHERE id = ?"
    }
}
