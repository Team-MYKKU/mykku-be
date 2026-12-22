package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.tuple
import org.assertj.core.groups.Tuple
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@DisplayName("FCM 토큰 - 같은 token을 여러 deviceId로 등록한 뒤의 목록 응답과 그 뒤 등록 응답 (BUG-31)")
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
    @DisplayName(
        "같은 token 행이 둘이어도 등록은 행이 하나일 때와 같다 - 본인 새 기기는 행을 더하고, 본인 기존 기기는 그 행을 쓰고, " +
            "다른 회원은 앞 회원의 그 token 행을 모두 지운다 (BUG-31 좁은 안, 수정 전에는 셋 다 500 C402)"
    )
    fun `registerToken - 같은 token 행이 둘이어도 등록은 200이고 다른 회원이 등록할 때만 앞 회원의 행을 지운다`() {
        val member = createMemberAfterDecoy("fcmdupfail")
        val otherMember = createMember("fcmdupfailother")
        val phoneId = registeredIdOf(register(member, PHONE_DEVICE, "ANDROID"))
        registeredIdOf(register(member, TABLET_DEVICE, null))

        registeredIdOf(register(member, "third-device", "IOS"))
        assertThat(registeredIdOf(register(member, PHONE_DEVICE, "IOS"))).isEqualTo(phoneId)
        assertThat(listedTokens(member).map { it.toList()[1] })
            .containsExactlyInAnyOrder(PHONE_DEVICE, TABLET_DEVICE, "third-device")

        val otherId = registeredIdOf(register(otherMember, "other-device", "IOS"))
        assertThat(listedTokens(member)).isEmpty()
        assertThat(listedTokens(otherMember).map { it.toList()[0] }).containsExactly(otherId)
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

    private companion object {
        const val SHARED_TOKEN = "shared_duplicate_token"
        const val PHONE_DEVICE = "phone-device"
        const val TABLET_DEVICE = "alpha-tablet"
        const val INSERT_DECOY_TOKEN = "INSERT INTO fcm_token (member_id, token, device_id, device_type, created_at, " +
            "updated_at) VALUES (?, 'decoy_token', 'decoy-device', 'IOS', '2001-03-01 10:00:00', '2001-03-01 10:00:00')"
        const val SELECT_TOKEN_VALUES = "SELECT token FROM fcm_token WHERE member_id = ? ORDER BY id"
        const val SELECT_CREATED_AT = "SELECT created_at FROM fcm_token WHERE id = ?"
    }
}
