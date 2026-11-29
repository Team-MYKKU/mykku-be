package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notification.adapter.output.persistence.entity.FcmTokenJpaEntity
import com.example.mykku.notification.adapter.output.persistence.repository.FcmTokenJpaRepository
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("FcmTokenController 통합 테스트")
class FcmTokenControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var fcmTokenJpaRepository: FcmTokenJpaRepository

    private fun createFcmToken(
        member: MemberJpaEntity,
        token: String,
        deviceId: String,
        deviceType: String? = null
    ): FcmTokenJpaEntity {
        return fcmTokenJpaRepository.save(
            FcmTokenJpaEntity(
                member = member,
                token = token,
                deviceId = deviceId,
                deviceType = deviceType
            )
        )
    }

    @Test
    @DisplayName("FCM 토큰 등록 - 정상 케이스")
    fun `registerToken - 정상적으로 FCM 토큰을 등록한다`() {
        val member = createAndSaveMember(
            nickname = "TestUser",
            email = "test@example.com"
        )
        val authHeader = getBearerToken(member.id)

        val request = mapOf(
            "token" to "test_fcm_token_123",
            "deviceId" to "device_001",
            "deviceType" to "ANDROID"
        )

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/fcm-tokens")
            .then()
            .statusCode(200)
            .body("message", equalTo("FCM 토큰이 성공적으로 등록되었습니다."))
            .body("data.deviceId", equalTo("device_001"))
            .body("data.deviceType", equalTo("ANDROID"))
    }

    @Test
    @DisplayName("FCM 토큰 등록 - 이미 존재하는 deviceId는 토큰을 갱신한다")
    fun `registerToken - 이미 존재하는 deviceId는 토큰을 갱신한다`() {
        val member = createAndSaveMember(
            nickname = "TestUser",
            email = "test@example.com"
        )
        val existingToken = createFcmToken(
            member = member,
            token = "old_token",
            deviceId = "device_001",
            deviceType = "ANDROID"
        )
        val authHeader = getBearerToken(member.id)

        val request = mapOf(
            "token" to "new_token_updated",
            "deviceId" to "device_001",
            "deviceType" to "ANDROID"
        )

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/fcm-tokens")
            .then()
            .statusCode(200)
            .body("message", equalTo("FCM 토큰이 성공적으로 등록되었습니다."))

        val updatedToken = fcmTokenJpaRepository.findById(existingToken.id!!).get()
        assertThat(updatedToken.token).isEqualTo("new_token_updated")
    }

    @Test
    @DisplayName("FCM 토큰 등록 - 같은 회원이 같은 deviceId와 token으로 다시 등록해도 행을 새로 만들지 않는다")
    fun `registerToken - 같은 회원이 같은 deviceId와 token으로 다시 등록하면 첫 등록과 같은 id를 주고 행은 하나다`() {
        val member = createMember("fcmrepeat")
        val otherMember = createMember("fcmrepeatother")
        val otherSameDevice = createFcmToken(member = otherMember, token = "other_token", deviceId = SHARED_DEVICE)

        val firstId = registerToken(member, "repeat_token", SHARED_DEVICE)
        val secondId = registerToken(member, "repeat_token", SHARED_DEVICE)

        assertThat(secondId).isEqualTo(firstId)
        assertThat(tokenIdsOf(member)).containsExactly(firstId)
        assertThat(fcmTokenJpaRepository.findById(firstId).get().token).isEqualTo("repeat_token")
        assertThat(tokenIdsOf(otherMember)).containsExactly(otherSameDevice.id)
    }

    @Test
    @DisplayName("FCM 토큰 등록 - 다른 회원이 가진 token이면 이전 회원의 그 token 행을 지운다")
    fun `registerToken - 다른 회원이 가진 token을 등록하면 이전 회원의 그 token 행을 지우고 요청 회원의 행을 만든다`() {
        val previousOwner = createMember("fcmprevowner")
        val newOwner = createMember("fcmnewowner")
        val switched = createFcmToken(member = previousOwner, token = "switch_token", deviceId = SHARED_DEVICE)
        val previousOwnerTablet = createFcmToken(member = previousOwner, token = "tablet_token", deviceId = "tablet")

        val registeredId = registerToken(newOwner, "switch_token", SHARED_DEVICE)

        assertThat(fcmTokenJpaRepository.findById(switched.id!!)).isEmpty()
        assertThat(tokenIdsOf(previousOwner)).containsExactly(previousOwnerTablet.id)
        assertThat(tokenIdsOf(newOwner)).containsExactly(registeredId)
        assertThat(fcmTokenJpaRepository.findById(registeredId).get().token).isEqualTo("switch_token")
    }

    @Test
    @DisplayName("FCM 토큰 등록 - 인증되지 않은 사용자")
    fun `registerToken - 인증되지 않은 사용자는 등록할 수 없다`() {
        val request = mapOf(
            "token" to "test_fcm_token",
            "deviceId" to "device_001"
        )

        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/fcm-tokens")
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
    }

    @Test
    @DisplayName("FCM 토큰 등록 - 필수 필드 누락")
    fun `registerToken - 필수 필드가 누락되면 실패한다`() {
        val member = createAndSaveMember()
        val authHeader = getBearerToken(member.id)

        val request = mapOf("deviceId" to "device_001")

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/fcm-tokens")
            .then()
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
            .body("message", equalTo(CommonErrorCode.INVALID_INPUT.message))
    }

    @Test
    @DisplayName("FCM 토큰 목록 조회 - 정상 케이스")
    fun `getTokens - 정상적으로 FCM 토큰 목록을 조회한다`() {
        val member = createAndSaveMember()
        createFcmToken(
            member = member,
            token = "token1",
            deviceId = "device_001",
            deviceType = "ANDROID"
        )
        createFcmToken(
            member = member,
            token = "token2",
            deviceId = "device_002",
            deviceType = "IOS"
        )
        val authHeader = getBearerToken(member.id)

        RestAssured.given()
            .header("Authorization", authHeader)
            .`when`()
            .get("/api/v1/fcm-tokens")
            .then()
            .statusCode(200)
            .body("message", equalTo("FCM 토큰 목록을 성공적으로 조회했습니다."))
            .body("data", hasSize<Any>(2))
    }

    @Test
    @DisplayName("FCM 토큰 목록 조회 - 인증되지 않은 사용자")
    fun `getTokens - 인증되지 않은 사용자는 조회할 수 없다`() {
        RestAssured.given()
            .`when`()
            .get("/api/v1/fcm-tokens")
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
    }

    @Test
    @DisplayName("FCM 토큰 삭제 - 정상 케이스")
    fun `deleteToken - 정상적으로 FCM 토큰을 삭제한다`() {
        val member = createAndSaveMember()
        createFcmToken(
            member = member,
            token = "token1",
            deviceId = "device_001"
        )
        val authHeader = getBearerToken(member.id)

        RestAssured.given()
            .header("Authorization", authHeader)
            .`when`()
            .delete("/api/v1/fcm-tokens/device_001")
            .then()
            .statusCode(200)
            .body("message", equalTo("FCM 토큰이 삭제되었습니다."))

        assertThat(fcmTokenJpaRepository.existsByMemberIdAndDeviceId(member.id, "device_001")).isFalse()
    }

    @Test
    @DisplayName("FCM 토큰 삭제 - 같은 deviceId를 가진 다른 회원의 토큰은 남는다")
    fun `deleteToken - 같은 deviceId를 가진 다른 회원의 토큰은 남기고 요청 회원의 그 기기 토큰만 삭제한다`() {
        val owner = createMember("fcmowner")
        val requester = createMember("fcmrequester")
        val ownerSameDevice = createFcmToken(member = owner, token = "owner_token", deviceId = SHARED_DEVICE)
        val requesterSameDevice = createFcmToken(member = requester, token = "own_token", deviceId = SHARED_DEVICE)
        val requesterTablet = createFcmToken(member = requester, token = "own_tablet_token", deviceId = "tablet")

        deleteToken(requester, SHARED_DEVICE)
            .statusCode(200)
            .body("message", equalTo("FCM 토큰이 삭제되었습니다."))

        assertThat(fcmTokenJpaRepository.findById(requesterSameDevice.id!!)).isEmpty()
        assertThat(tokenIdsOf(owner)).containsExactly(ownerSameDevice.id)
        assertThat(tokenIdsOf(requester)).containsExactly(requesterTablet.id)
    }

    @Test
    @DisplayName("FCM 토큰 삭제 - 인증되지 않은 사용자")
    fun `deleteToken - 인증되지 않은 사용자는 삭제할 수 없다`() {
        RestAssured.given()
            .`when`()
            .delete("/api/v1/fcm-tokens/device_001")
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
    }

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private fun tokenIdsOf(member: MemberJpaEntity): List<Long?> =
        fcmTokenJpaRepository.findAllByMemberId(member.id).map { it.id }

    private fun registerToken(member: MemberJpaEntity, token: String, deviceId: String): Long =
        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .contentType(ContentType.JSON)
            .body(mapOf("token" to token, "deviceId" to deviceId))
            .`when`()
            .post("/api/v1/fcm-tokens")
            .then()
            .statusCode(200)
            .body("message", equalTo("FCM 토큰이 성공적으로 등록되었습니다."))
            .body("data.deviceId", equalTo(deviceId))
            .extract()
            .jsonPath()
            .getLong("data.id")

    private fun deleteToken(member: MemberJpaEntity, deviceId: String): ValidatableResponse =
        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .`when`()
            .delete("/api/v1/fcm-tokens/{deviceId}", deviceId)
            .then()

    companion object {
        private const val SHARED_DEVICE = "shared_device"
    }
}
