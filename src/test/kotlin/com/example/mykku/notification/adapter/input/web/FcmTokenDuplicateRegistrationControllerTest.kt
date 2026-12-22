package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.tuple
import org.assertj.core.groups.Tuple
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName(
    "FCM 토큰 - 같은 token 행이 여럿이어도 등록은 행이 하나일 때와 같은 규칙으로 200이다: 다른 회원의 그 token 행만 지우고 " +
        "본인의 다른 기기 행은 남긴다 (BUG-31 좁은 안)"
)
class FcmTokenDuplicateRegistrationControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var owner: MemberJpaEntity

    private lateinit var other: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        owner = createMember("fcmowner")
        other = createMember("fcmother")
    }

    @Test
    fun `본인 행이 둘인 token을 새 기기로 등록하면 200이고 두 행을 남긴 채 새 기기 행을 더한다`() {
        val kept = listOf(insertToken(owner, "phone"), insertToken(owner, "tablet"))

        val response = register(owner, "laptop")

        assertThat(response.statusCode).isEqualTo(OK)
        assertThat(rowsOf(owner)).containsExactlyInAnyOrder(
            tuple(kept[0], "phone"), tuple(kept[1], "tablet"), tuple(response.registeredId(), "laptop")
        )
    }

    @Test
    fun `본인 행이 둘인 token을 이미 등록한 기기로 다시 등록하면 200이고 그 기기 행을 그대로 쓴다`() {
        val phone = insertToken(owner, "phone")
        val tablet = insertToken(owner, "tablet")

        val response = register(owner, "phone")

        assertThat(response.statusCode).isEqualTo(OK)
        assertThat(response.registeredId()).isEqualTo(phone)
        assertThat(rowsOf(owner)).containsExactlyInAnyOrder(tuple(phone, "phone"), tuple(tablet, "tablet"))
    }

    @Test
    fun `한 회원의 행이 둘인 token을 다른 회원이 등록하면 200이고 앞 회원의 그 token 행을 모두 지운다`() {
        insertToken(owner, "phone")
        insertToken(owner, "tablet")

        val response = register(other, "shared-phone")

        assertThat(response.statusCode).isEqualTo(OK)
        assertThat(rowsOf(owner)).isEmpty()
        assertThat(rowsOf(other)).containsExactly(tuple(response.registeredId(), "shared-phone"))
    }

    @Test
    fun `두 회원이 같은 token 행을 가지면 한 회원의 등록은 200이고 다른 회원의 행만 지우고 본인 행은 남긴다`() {
        val phone = insertToken(owner, "phone")
        insertToken(other, "other-phone")

        val response = register(owner, "laptop")

        assertThat(response.statusCode).isEqualTo(OK)
        assertThat(rowsOf(owner))
            .containsExactlyInAnyOrder(tuple(phone, "phone"), tuple(response.registeredId(), "laptop"))
        assertThat(rowsOf(other)).isEmpty()
    }

    private fun register(member: MemberJpaEntity, deviceId: String): Response = RestAssured.given()
        .headers(createAuthHeaders(member.id)).contentType(ContentType.JSON)
        .body(mapOf("token" to TOKEN, "deviceId" to deviceId, "deviceType" to "ANDROID"))
        .post("/api/v1/fcm-tokens")

    private fun Response.registeredId(): Long = jsonPath().getLong("data.id")

    private fun insertToken(member: MemberJpaEntity, deviceId: String): Long {
        jdbcTemplate.update(INSERT_TOKEN, member.id, TOKEN, deviceId)
        return jdbcTemplate.queryForObject(SELECT_ID, Long::class.java, member.id, deviceId)!!
    }

    private fun rowsOf(member: MemberJpaEntity): List<Tuple> =
        jdbcTemplate.query(SELECT_ROWS, { rs, _ -> tuple(rs.getLong("id"), rs.getString("device_id")) }, member.id)

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private companion object {
        const val OK = 200
        const val TOKEN = "duplicated-fcm-token"
        const val INSERT_TOKEN = "INSERT INTO fcm_token (member_id, token, device_id, device_type, created_at, " +
            "updated_at) VALUES (?, ?, ?, 'ANDROID', NOW(6), NOW(6))"
        const val SELECT_ID = "SELECT id FROM fcm_token WHERE member_id = ? AND device_id = ?"
        const val SELECT_ROWS =
            "SELECT id, device_id FROM fcm_token WHERE member_id = ? AND token = '$TOKEN' ORDER BY id"
    }
}
