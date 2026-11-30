package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.DatetimeSecondColumn
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("FCM 토큰 등록 응답과 목록의 createdAt 관계(초 단위 저장) 통합 테스트")
class FcmTokenCreatedAtPrecisionControllerTest : BaseControllerTest() {

    @Test
    @DisplayName(
        "현재 동작: FCM 토큰 목록의 createdAt은 신규 등록 응답의 createdAt(저장 전 서버 시각)을 " +
            "초 단위 DATETIME 열에 반올림해 저장한 값이다"
    )
    fun `getTokens - 현재 동작 - 목록 createdAt은 신규 등록 응답 createdAt을 초 단위로 반올림한 값이다`() {
        val member = createAndSaveMember()

        val registered = register(member, token = "first-token", deviceId = DEVICE_ID)
        val listed = tokens(member)

        assertThat(listed.path<Int>("data[0].id")).isEqualTo(registered.path<Int>("data.id"))
        assertThat(createdAtOf(listed, "data[0].createdAt"))
            .isEqualTo(DatetimeSecondColumn.storedValueOf(createdAtOf(registered, "data.createdAt")))
    }

    @Test
    @DisplayName("현재 동작: 같은 deviceId로 다시 등록한 응답의 createdAt은 저장된 값을 다시 읽은 것이라 목록의 createdAt과 같다")
    fun `registerToken - 현재 동작 - 같은 deviceId 재등록 응답 createdAt은 목록 createdAt과 같다`() {
        val member = createAndSaveMember()
        register(member, token = "first-token", deviceId = DEVICE_ID)

        val reRegistered = register(member, token = "second-token", deviceId = DEVICE_ID)
        val listed = tokens(member)

        assertThat(reRegistered.path<Int>("data.id")).isEqualTo(listed.path<Int>("data[0].id"))
        assertThat(reRegistered.path<String>("data.createdAt")).isEqualTo(listed.path<String>("data[0].createdAt"))
    }

    private fun register(member: MemberJpaEntity, token: String, deviceId: String): ExtractableResponse<Response> =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .contentType(ContentType.JSON)
            .body(mapOf("token" to token, "deviceId" to deviceId, "deviceType" to "ANDROID"))
            .`when`()
            .post("/api/v1/fcm-tokens")
            .then()
            .statusCode(200)
            .extract()

    private fun tokens(member: MemberJpaEntity): ExtractableResponse<Response> =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .get("/api/v1/fcm-tokens")
            .then()
            .statusCode(200)
            .extract()

    private fun createdAtOf(response: ExtractableResponse<Response>, path: String): LocalDateTime =
        LocalDateTime.parse(response.path<String>(path))

    private companion object {
        const val DEVICE_ID = "precision-device"
    }
}
