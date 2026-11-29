package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.event.exception.EventErrorCode
import io.restassured.RestAssured
import io.restassured.specification.RequestSpecification
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("이벤트 조회 API의 없는 eventId(EV001) 통합 테스트")
class EventNotFoundControllerTest : BaseControllerTest() {

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(longs = [999999L, 0L, -1L])
    @DisplayName("이벤트 상세 조회 - 없는 eventId(0 이하 포함)는 유효한 토큰이어도 404 EV001이다")
    fun `getEventDetail - 없는 eventId는 404 EV001이다`(eventId: Long) {
        expectEventNotFound(memberRequest(), "/api/v1/events/{eventId}", eventId)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(longs = [999999L, 0L, -1L])
    @DisplayName("이벤트 당첨자 목록 조회 - 없는 eventId(0 이하 포함)는 404 EV001이다")
    fun `getEventWinners - 없는 eventId는 404 EV001이다`(eventId: Long) {
        expectEventNotFound(RestAssured.given(), "/api/v1/events/{eventId}/winners", eventId)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(longs = [999999L, 0L, -1L])
    @DisplayName("당첨자 발표 공지 조회 - 없는 eventId(0 이하 포함)는 404 EV001이다")
    fun `getEventWinnerAnnouncement - 없는 eventId는 404 EV001이다`(eventId: Long) {
        expectEventNotFound(RestAssured.given(), "/api/v1/events/{eventId}/winner-announcement", eventId)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(longs = [999999L, 0L, -1L])
    @DisplayName("당첨 여부 조회 - 없는 eventId(0 이하 포함)는 유효한 토큰이어도 404 EV001이다")
    fun `getMyWinnerStatus - 없는 eventId는 404 EV001이다`(eventId: Long) {
        expectEventNotFound(memberRequest(), "/api/v1/events/{eventId}/my-winner-status", eventId)
    }

    private fun memberRequest(): RequestSpecification {
        return RestAssured.given().headers(createAuthHeaders(createAndSaveMember().id))
    }

    private fun expectEventNotFound(request: RequestSpecification, path: String, eventId: Long) {
        request.`when`()
            .get(path, eventId)
            .then()
            .statusCode(404)
            .body("code", equalTo(EventErrorCode.EVENT_NOT_FOUND.code))
    }
}
