package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notification.adapter.output.persistence.entity.NotificationJpaEntity
import com.example.mykku.notification.adapter.output.persistence.repository.NotificationJpaRepository
import com.example.mykku.notification.domain.vo.NotificationType
import com.example.mykku.notification.exception.NotificationErrorCode
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("알림 읽음 처리·삭제의 하드 삭제된 알림 ID 404 통합 테스트")
class NotificationNotFoundControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var notificationJpaRepository: NotificationJpaRepository

    private lateinit var receiver: MemberJpaEntity
    private var keptId: Long = 0
    private var deletedId: Long = 0

    @BeforeEach
    fun setUp() {
        receiver = createAndSaveMember(memberId = "receiver", email = "receiver@example.com", socialId = "receiver1")
        val sender = createAndSaveMember(memberId = "sender", email = "sender@example.com", socialId = "sender1")
        keptId = saveNotification(sender, "남는 알림")
        deletedId = saveNotification(sender, "지울 알림")
        request("DELETE", "/api/v1/notifications/$deletedId").statusCode(200)
    }

    @Test
    @DisplayName("알림 읽음 처리 - 삭제 API로 지운 알림 ID면 404 NF001이고 남은 알림은 읽지 않은 상태 그대로다")
    fun `markAsRead - 하드 삭제된 알림 ID는 404 NF001이다`() {
        request("PATCH", "/api/v1/notifications/$deletedId/read")
            .statusCode(404)
            .body("code", equalTo(NotificationErrorCode.NOTIFICATION_NOT_FOUND.code))
            .body("message", equalTo(NotificationErrorCode.NOTIFICATION_NOT_FOUND.message))

        assertThat(storedIdAndIsRead()).containsExactly(keptId to false)
    }

    @Test
    @DisplayName("알림 삭제 - 삭제 API로 이미 지운 알림 ID를 다시 삭제하면 404 NF001이고 남은 알림은 그대로다")
    fun `deleteNotification - 하드 삭제된 알림 ID는 404 NF001이다`() {
        request("DELETE", "/api/v1/notifications/$deletedId")
            .statusCode(404)
            .body("code", equalTo(NotificationErrorCode.NOTIFICATION_NOT_FOUND.code))
            .body("message", equalTo(NotificationErrorCode.NOTIFICATION_NOT_FOUND.message))

        assertThat(storedIdAndIsRead()).containsExactly(keptId to false)
    }

    @ParameterizedTest(name = "{displayName} [{0} {1}]")
    @CsvSource("PATCH, /api/v1/notifications/0/read", "DELETE, /api/v1/notifications/0")
    @DisplayName("현재 동작 - 인증한 요청의 알림 ID가 0이면 NotificationId 검증에 걸려 500 C402이고 알림이 그대로다")
    fun `현재 동작 - 알림 ID 0은 500 C402다`(method: String, path: String) {
        request(method, path)
            .statusCode(500)
            .body("code", equalTo(CommonErrorCode.INTERNAL_SERVER_ERROR.code))
            .body("message", equalTo(CommonErrorCode.INTERNAL_SERVER_ERROR.message))

        assertThat(storedIdAndIsRead()).containsExactly(keptId to false)
    }

    @ParameterizedTest(name = "{displayName} [{0} {1}]")
    @CsvSource(
        "PATCH, /api/v1/notifications/0/read", "PATCH, /api/v1/notifications/-1/read",
        "DELETE, /api/v1/notifications/0", "DELETE, /api/v1/notifications/-1"
    )
    @DisplayName("인증한 요청의 알림 ID가 0 이하면 없는 알림 ID와 같은 404 NF001 바이트이고 알림이 그대로다 (BUG-33)")
    fun `알림 ID 0 이하는 404 NF001이다`(method: String, path: String) {
        val response = RestAssured.given()
            .header("Authorization", getBearerToken(receiver.id))
            .`when`()
            .request(method, path)

        ErrorResponseBytes.assertExact(response, NotificationErrorCode.NOTIFICATION_NOT_FOUND)
        assertThat(storedIdAndIsRead()).containsExactly(keptId to false)
    }

    private fun saveNotification(sender: MemberJpaEntity, content: String): Long =
        notificationJpaRepository.save(
            NotificationJpaEntity(
                type = NotificationType.FEED_LIKE, sender = sender, receiver = receiver, content = content
            )
        ).id!!

    private fun storedIdAndIsRead(): List<Pair<Long?, Boolean>> =
        notificationJpaRepository.findAll().map { it.id to it.isRead }

    private fun request(method: String, path: String): ValidatableResponse =
        RestAssured.given()
            .header("Authorization", getBearerToken(receiver.id))
            .`when`()
            .request(method, path)
            .then()
}
