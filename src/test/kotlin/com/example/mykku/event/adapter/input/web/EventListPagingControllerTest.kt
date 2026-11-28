package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventStatusType
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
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

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = ["/api/v1/events?page=-1", "/api/v1/events/my-awards?page=-1"])
    @DisplayName("이벤트 목록·내 당첨 목록 조회 - 유효한 토큰이면 음수 page는 400 C103")
    fun `getEvents getMyAwardEvents - 음수 page는 400 C103을 반환한다`(uri: String) {
        getWithToken(uri, createAndSaveMember().id)
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_PAGE_NUMBER.code))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(
        strings = [
            "/api/v1/events?size=0",
            "/api/v1/events?size=1001",
            "/api/v1/events/my-awards?size=0",
            "/api/v1/events/my-awards?size=1001"
        ]
    )
    @DisplayName("이벤트 목록·내 당첨 목록 조회 - 유효한 토큰이면 1 미만이거나 1000을 넘는 size는 400 C104")
    fun `getEvents getMyAwardEvents - 범위 밖 size는 400 C104를 반환한다`(uri: String) {
        getWithToken(uri, createAndSaveMember().id)
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_PAGE_SIZE.code))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(
        strings = [
            "/api/v1/events?page=abc",
            "/api/v1/events?size=abc",
            "/api/v1/events/my-awards?page=abc",
            "/api/v1/events/my-awards?size=abc"
        ]
    )
    @DisplayName("이벤트 목록·내 당첨 목록 조회 - 유효한 토큰이면 숫자가 아닌 page·size는 400 C106")
    fun `getEvents getMyAwardEvents - 숫자가 아닌 page와 size는 400 C106을 반환한다`(uri: String) {
        getWithToken(uri, createAndSaveMember().id)
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_PARAMETER_TYPE.code))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = ["/api/v1/events?page=0&size=1", "/api/v1/events/my-awards?page=0&size=1"])
    @DisplayName("이벤트 목록·내 당첨 목록 조회 - 유효한 토큰이면 하한 경계값 page=0·size=1은 200이고 그 값을 그대로 응답한다")
    fun `getEvents getMyAwardEvents - 하한 경계값 page 0과 size 1은 200을 반환한다`(uri: String) {
        getWithToken(uri, createAndSaveMember().id)
            .statusCode(200)
            .body("data.page", equalTo(0))
            .body("data.size", equalTo(1))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = ["/api/v1/events?page=-1", "/api/v1/events/my-awards?page=-1"])
    @DisplayName("이벤트 목록·내 당첨 목록 조회 - 토큰이 없으면 page 범위 검사보다 인증 검사가 먼저라 음수 page도 401 AU201")
    fun `getEvents getMyAwardEvents - 토큰이 없으면 음수 page보다 401 AU201이 먼저다`(uri: String) {
        getWithoutToken(uri)
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = ["/api/v1/events?page=abc", "/api/v1/events/my-awards?page=abc"])
    @DisplayName("이벤트 목록·내 당첨 목록 조회 - 토큰이 없어도 page 형식 변환이 인증 검사보다 먼저라 숫자가 아닌 page는 400 C106")
    fun `getEvents getMyAwardEvents - 토큰이 없어도 숫자가 아닌 page는 400 C106이 먼저다`(uri: String) {
        getWithoutToken(uri)
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_PARAMETER_TYPE.code))
    }

    private fun getWithToken(uri: String, memberPk: Long): ValidatableResponse {
        return RestAssured.given()
            .header("Authorization", getBearerToken(memberPk))
            .`when`()
            .get(uri)
            .then()
    }

    private fun getWithoutToken(uri: String): ValidatableResponse {
        return RestAssured.given()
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
