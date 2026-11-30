package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.tuple
import org.assertj.core.groups.Tuple
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("FCM 토큰 목록 조회 - 한 회원의 여러 기기 목록 구성 현재 동작")
class FcmTokenMultiDeviceListControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("현재 동작 - 한 회원의 기기가 여럿이면 목록에 그 회원의 기기만 모두 나온다(정렬 순서는 보장하지 않아 단언하지 않는다) (BUG-31)")
    fun `getTokens - 현재 동작 - 기기가 여럿이면 그 회원의 기기만 빠짐없이 준다`() {
        val decoy = createMember("fcmorderdecoy")
        val owner = createMember("fcmorderowner")
        STORED_IN_THIS_ORDER.forEach { insertToken(if (it.ownedByOwner) owner else decoy, it) }

        assertThat(listedTokens(owner)).containsExactlyInAnyOrder(
            tuple(23L, "apple-watch", null, "2001-03-04T10:00:00"),
            tuple(25L, "banana-phone", "ANDROID", "2001-03-03T10:00:00"),
            tuple(22L, "cherry-tab", "IOS", "2001-03-01T10:00:00"),
            tuple(24L, "durian-pad", null, "2001-03-02T10:00:00")
        )
        assertThat(listedTokens(decoy)).extracting<Any?> { it.toList().first() }.containsExactlyInAnyOrder(21L, 26L)
    }

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private fun insertToken(member: MemberJpaEntity, row: StoredToken) {
        jdbcTemplate.update(
            INSERT_TOKEN, row.id, member.id, row.token, row.deviceId, row.deviceType, row.createdAt, row.createdAt
        )
    }

    private fun listedTokens(member: MemberJpaEntity): List<Tuple> =
        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .`when`()
            .get("/api/v1/fcm-tokens")
            .then()
            .statusCode(200)
            .body("message", equalTo("FCM 토큰 목록을 성공적으로 조회했습니다."))
            .extract()
            .jsonPath()
            .getList<Map<String, Any?>>("data")
            .map { tuple((it["id"] as Number).toLong(), it["deviceId"], it["deviceType"], it["createdAt"]) }

    private data class StoredToken(
        val id: Long,
        val ownedByOwner: Boolean,
        val deviceId: String,
        val deviceType: String?,
        val createdAt: String,
        val token: String
    )

    private companion object {
        const val INSERT_TOKEN = "INSERT INTO fcm_token (id, member_id, token, device_id, device_type, created_at, " +
            "updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)"
        val STORED_IN_THIS_ORDER = listOf(
            StoredToken(24, true, "durian-pad", null, "2001-03-02 10:00:00", "order-token-c"),
            StoredToken(21, false, "aardvark-decoy", "IOS", "2001-03-05 10:00:00", "order-token-x"),
            StoredToken(23, true, "apple-watch", null, "2001-03-04 10:00:00", "order-token-d"),
            StoredToken(22, true, "cherry-tab", "IOS", "2001-03-01 10:00:00", "order-token-b"),
            StoredToken(26, false, "zebra-decoy", "ANDROID", "2001-02-28 10:00:00", "order-token-y"),
            StoredToken(25, true, "banana-phone", "ANDROID", "2001-03-03 10:00:00", "order-token-a")
        )
    }
}
