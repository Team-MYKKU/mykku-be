package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notification.adapter.output.persistence.entity.FcmTokenJpaEntity
import com.example.mykku.notification.adapter.output.persistence.repository.FcmTokenJpaRepository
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

@DisplayName("FCM 토큰 등록 - token 소유 회수와 같은 token 중복 등록 통합 테스트")
class FcmTokenOwnershipControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var fcmTokenJpaRepository: FcmTokenJpaRepository

    @Test
    @DisplayName("FCM 토큰 등록 - 다른 회원이 가진 token을 요청 회원의 등록된 다른 기기로 등록하면 이전 회원의 그 행을 지우고 요청 회원 행의 token만 바꾼다")
    fun `registerToken - 다른 회원 기기의 token을 요청 회원의 기존 기기로 등록하면 이전 행이 지워지고 요청 회원 행은 id를 유지한 채 token이 바뀐다`() {
        val previousOwner = createMember("fcmprevious")
        val requester = createMember("fcmrequester")
        val previousPhone = createFcmToken(previousOwner, SHARED_TOKEN, "previous_phone")
        val previousTablet = createFcmToken(previousOwner, "previous_tablet_token", "previous_tablet")
        val requesterPhone = createFcmToken(requester, "requester_old_token", "requester_phone")

        val registeredId = registeredIdOf(register(requester, SHARED_TOKEN, "requester_phone"))

        assertThat(registeredId).isEqualTo(requesterPhone.id)
        assertThat(fcmTokenJpaRepository.findById(previousPhone.id!!)).isEmpty()
        assertThat(rowsOf(previousOwner))
            .containsExactly(tuple(previousTablet.id, "previous_tablet", "previous_tablet_token"))
        assertThat(rowsOf(requester)).containsExactly(tuple(requesterPhone.id, "requester_phone", SHARED_TOKEN))
    }

    @Test
    @DisplayName("현재 동작 - 같은 회원이 같은 token을 다른 deviceId로 등록하면 200이고 그 회원에게 같은 token 행이 둘 생긴다 (BUG-31)")
    fun `registerToken - 현재 동작 - 같은 token을 다른 deviceId로 다시 등록하면 새 행이 생겨 같은 token 행이 둘이 된다`() {
        val member = createMember("fcmduplicate")

        val firstId = registeredIdOf(register(member, SHARED_TOKEN, "first_device"))
        val secondId = registeredIdOf(register(member, SHARED_TOKEN, "second_device"))

        assertThat(secondId).isNotEqualTo(firstId)
        assertThat(rowsOf(member)).containsExactlyInAnyOrder(
            tuple(firstId, "first_device", SHARED_TOKEN),
            tuple(secondId, "second_device", SHARED_TOKEN)
        )
        assertThat(fcmTokenJpaRepository.count()).isEqualTo(2)
    }

    @Test
    @DisplayName(
        "같은 token 행이 둘이어도 본인 새 기기·본인 기존 기기 등록은 200이고 행을 지우지 않으며, 다른 회원 등록은 200이고 " +
            "앞 회원의 그 token 행을 모두 지운다 (BUG-31 좁은 안, 수정 전에는 500 C402)"
    )
    fun `registerToken - 같은 token 행이 둘이어도 등록은 200이고 다른 회원 등록만 앞 회원의 행을 지운다`() {
        val member = createMember("fcmduplicate")
        val otherMember = createMember("fcmdupother")
        val first = createFcmToken(member, SHARED_TOKEN, "first_device")
        val second = createFcmToken(member, SHARED_TOKEN, "second_device")

        val third = registeredIdOf(register(member, SHARED_TOKEN, "third_device"))
        assertThat(registeredIdOf(register(member, SHARED_TOKEN, "first_device"))).isEqualTo(first.id)
        assertThat(rowsOf(member)).containsExactlyInAnyOrder(
            tuple(first.id, "first_device", SHARED_TOKEN),
            tuple(second.id, "second_device", SHARED_TOKEN),
            tuple(third, "third_device", SHARED_TOKEN)
        )

        val other = registeredIdOf(register(otherMember, SHARED_TOKEN, "other_device"))
        assertThat(rowsOf(member)).isEmpty()
        assertThat(rowsOf(otherMember)).containsExactly(tuple(other, "other_device", SHARED_TOKEN))
    }

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private fun createFcmToken(member: MemberJpaEntity, token: String, deviceId: String): FcmTokenJpaEntity =
        fcmTokenJpaRepository.save(FcmTokenJpaEntity(member = member, token = token, deviceId = deviceId))

    private fun rowsOf(member: MemberJpaEntity): List<Tuple> =
        fcmTokenJpaRepository.findAllByMemberId(member.id).map { tuple(it.id, it.deviceId, it.token) }

    private fun register(member: MemberJpaEntity, token: String, deviceId: String): ValidatableResponse =
        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .contentType(ContentType.JSON)
            .body(mapOf("token" to token, "deviceId" to deviceId))
            .`when`()
            .post("/api/v1/fcm-tokens")
            .then()

    private fun registeredIdOf(response: ValidatableResponse): Long =
        response.statusCode(200)
            .body("message", equalTo("FCM 토큰이 성공적으로 등록되었습니다."))
            .extract()
            .jsonPath()
            .getLong("data.id")

    companion object {
        private const val SHARED_TOKEN = "shared_fcm_token"
    }
}
