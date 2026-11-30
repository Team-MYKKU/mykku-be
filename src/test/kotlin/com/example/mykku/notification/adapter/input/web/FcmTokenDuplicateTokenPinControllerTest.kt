package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.entry
import org.assertj.core.api.Assertions.tuple
import org.assertj.core.groups.Tuple
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@DisplayName("FCM 토큰 - 같은 token을 여러 deviceId로 등록한 뒤의 목록 응답과 등록 500 응답 현재 동작")
class FcmTokenDuplicateTokenPinControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("현재 동작 - 같은 회원이 같은 token을 새 deviceId로 등록하면 목록 API가 두 기기를 모두 저장된 필드 값 그대로 준다 (BUG-31)")
    fun `getTokens - 현재 동작 - 같은 token을 두 deviceId로 등록하면 목록 응답에 두 기기가 모두 나온다`() {
        val member = createMemberAfterDecoy("fcmduplist")
        val phoneId = registeredIdOf(register(member, PHONE_DEVICE, "ANDROID"))
        val tabletId = registeredIdOf(register(member, TABLET_DEVICE, null))

        assertThat(listedTokens(member)).containsExactlyInAnyOrder(
            tuple(phoneId, PHONE_DEVICE, "ANDROID", storedCreatedAt(phoneId)),
            tuple(tabletId, TABLET_DEVICE, null, storedCreatedAt(tabletId))
        )
        assertThat(jdbcTemplate.queryForList(SELECT_TOKEN_VALUES, String::class.java, member.id))
            .containsExactly(SHARED_TOKEN, SHARED_TOKEN)
    }

    @Test
    @DisplayName("현재 동작 - 같은 token 행이 둘이면 누가 어느 기기로 등록해도 500 C402(본문 code·message뿐)이고 행과 목록 응답이 그대로다 (BUG-31)")
    fun `registerToken - 현재 동작 - 같은 token 행이 둘이면 등록은 500 C402이고 저장된 행과 목록 응답을 바꾸지 않는다`() {
        val member = createMemberAfterDecoy("fcmdupfail")
        val otherMember = createMember("fcmdupfailother")
        registeredIdOf(register(member, PHONE_DEVICE, "ANDROID"))
        registeredIdOf(register(member, TABLET_DEVICE, null))
        val rowsBefore = allTokenRows()
        val listBefore = tokenList(member).statusCode(200).extract().asString()

        listOf(member to "third-device", member to PHONE_DEVICE, otherMember to "other-device")
            .forEach { (requester, deviceId) -> assertInternalServerError(register(requester, deviceId, "IOS")) }

        assertThat(allTokenRows()).isEqualTo(rowsBefore)
        assertThat(tokenList(member).statusCode(200).extract().asString()).isEqualTo(listBefore)
        assertThat(listedTokens(otherMember)).isEmpty()
    }

    private fun createMemberAfterDecoy(memberId: String): MemberJpaEntity {
        val decoy = createMember("${memberId}decoy")
        jdbcTemplate.update(INSERT_DECOY_TOKEN, decoy.id)
        return createMember(memberId)
    }

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private fun register(member: MemberJpaEntity, deviceId: String, deviceType: String?): ValidatableResponse =
        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .contentType(ContentType.JSON)
            .body(mapOf("token" to SHARED_TOKEN, "deviceId" to deviceId, "deviceType" to deviceType))
            .`when`()
            .post("/api/v1/fcm-tokens")
            .then()

    private fun registeredIdOf(response: ValidatableResponse): Long =
        response.statusCode(200)
            .body("message", equalTo("FCM 토큰이 성공적으로 등록되었습니다."))
            .extract()
            .jsonPath()
            .getLong("data.id")

    private fun tokenList(member: MemberJpaEntity): ValidatableResponse =
        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .`when`()
            .get("/api/v1/fcm-tokens")
            .then()

    private fun listedTokens(member: MemberJpaEntity): List<Tuple> =
        tokenList(member).statusCode(200)
            .body("message", equalTo("FCM 토큰 목록을 성공적으로 조회했습니다."))
            .extract()
            .jsonPath()
            .getList<Map<String, Any?>>("data")
            .map { tuple((it["id"] as Number).toLong(), it["deviceId"], it["deviceType"], it["createdAt"]) }

    private fun storedCreatedAt(tokenId: Long): String {
        val createdAt = jdbcTemplate.queryForObject(SELECT_CREATED_AT, LocalDateTime::class.java, tokenId)
        return DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(createdAt)
    }

    private fun allTokenRows(): List<Map<String, Any?>> = jdbcTemplate.queryForList(SELECT_ALL_TOKENS)

    private fun assertInternalServerError(response: ValidatableResponse) {
        val body = response.statusCode(500)
            .contentType(ContentType.JSON)
            .extract()
            .jsonPath()
            .getMap<String, Any?>("")
        assertThat(body).containsOnly(
            entry("code", CommonErrorCode.INTERNAL_SERVER_ERROR.code),
            entry("message", CommonErrorCode.INTERNAL_SERVER_ERROR.message)
        )
    }

    private companion object {
        const val SHARED_TOKEN = "shared_duplicate_token"
        const val PHONE_DEVICE = "phone-device"
        const val TABLET_DEVICE = "alpha-tablet"
        const val INSERT_DECOY_TOKEN = "INSERT INTO fcm_token (member_id, token, device_id, device_type, created_at, " +
            "updated_at) VALUES (?, 'decoy_token', 'decoy-device', 'IOS', '2001-03-01 10:00:00', '2001-03-01 10:00:00')"
        const val SELECT_TOKEN_VALUES = "SELECT token FROM fcm_token WHERE member_id = ? ORDER BY id"
        const val SELECT_CREATED_AT = "SELECT created_at FROM fcm_token WHERE id = ?"
        const val SELECT_ALL_TOKENS = "SELECT id, member_id, token, device_id, device_type, created_at, updated_at " +
            "FROM fcm_token ORDER BY id"
    }
}
