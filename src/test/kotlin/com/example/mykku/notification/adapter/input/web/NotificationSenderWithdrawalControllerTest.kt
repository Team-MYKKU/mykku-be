package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notification.adapter.output.persistence.entity.NotificationJpaEntity
import com.example.mykku.notification.adapter.output.persistence.repository.NotificationJpaRepository
import com.example.mykku.notification.domain.vo.NotificationType
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("알림 목록의 발신자 정보와 발신자 탈퇴 통합 테스트")
class NotificationSenderWithdrawalControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var notificationJpaRepository: NotificationJpaRepository

    private lateinit var receiver: MemberJpaEntity
    private lateinit var leavingSender: MemberJpaEntity
    private var leavingId: Long = 0
    private var stayingId: Long = 0

    @BeforeEach
    fun setUp() {
        receiver = saveMember("receiver", "수신회원", "https://cdn.example.com/profile/receiver.png")
        leavingSender = saveMember("leavingSender", LEAVING_NICKNAME, LEAVING_PROFILE)
        val stayingSender = saveMember("stayingSender", STAYING_NICKNAME, "")
        leavingId = saveNotification(
            NotificationJpaEntity(
                type = NotificationType.FEED_COMMENT, sender = leavingSender, receiver = receiver,
                content = LEAVING_CONTENT, relatedResourceId = RELATED_FEED_ID, relatedResourceType = "FEED"
            )
        )
        stayingId = saveNotification(
            NotificationJpaEntity(
                type = NotificationType.FEED_LIKE, sender = stayingSender, receiver = receiver,
                content = STAYING_CONTENT, isRead = true
            )
        )
    }

    @Test
    @DisplayName("알림 목록 조회 - 발신자가 탈퇴 API로 탈퇴하면 그 알림은 남고 senderNickname·senderProfileImage만 null이 된다")
    fun `getNotifications - 탈퇴한 발신자의 알림은 남고 발신자 닉네임과 프로필 이미지만 null이 된다`() {
        assertThat(notificationsById(LIST_PATH)).isEqualTo(
            mapOf(leavingId to leavingView(LEAVING_NICKNAME, LEAVING_PROFILE), stayingId to stayingView())
        )

        withdrawByApi(leavingSender)

        assertThat(notificationsById(LIST_PATH)).isEqualTo(
            mapOf(leavingId to leavingView(null, null), stayingId to stayingView())
        )
    }

    @Test
    @DisplayName("읽지 않은 알림 목록 조회 - 발신자가 탈퇴 API로 탈퇴하면 그 알림은 남고 senderNickname·senderProfileImage만 null이 된다")
    fun `getUnreadNotifications - 탈퇴한 발신자의 알림은 남고 발신자 닉네임과 프로필 이미지만 null이 된다`() {
        assertThat(notificationsById(UNREAD_PATH))
            .isEqualTo(mapOf(leavingId to leavingView(LEAVING_NICKNAME, LEAVING_PROFILE)))

        withdrawByApi(leavingSender)

        assertThat(notificationsById(UNREAD_PATH)).isEqualTo(mapOf(leavingId to leavingView(null, null)))
    }

    private fun leavingView(nickname: String?, profileImage: String?): Map<String, Any?> = mapOf(
        "id" to leavingId.toInt(),
        "type" to "FEED_COMMENT",
        "senderNickname" to nickname,
        "senderProfileImage" to profileImage,
        "content" to LEAVING_CONTENT,
        "isRead" to false,
        "relatedResourceId" to RELATED_FEED_ID.toInt(),
        "relatedResourceType" to "FEED"
    )

    private fun stayingView(): Map<String, Any?> = mapOf(
        "id" to stayingId.toInt(),
        "type" to "FEED_LIKE",
        "senderNickname" to STAYING_NICKNAME,
        "senderProfileImage" to "",
        "content" to STAYING_CONTENT,
        "isRead" to true,
        "relatedResourceId" to null,
        "relatedResourceType" to null
    )

    private fun notificationsById(path: String): Map<Long, Map<String, Any?>> {
        val content: List<Map<String, Any?>> = RestAssured.given()
            .header("Authorization", getBearerToken(receiver.id))
            .`when`()
            .get(path)
            .then()
            .statusCode(200)
            .extract()
            .path("data.content")
        return content.associate { (it.getValue("id") as Int).toLong() to it - "createdAt" }
    }

    private fun withdrawByApi(member: MemberJpaEntity) {
        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .`when`()
            .delete("/api/v1/members/me")
            .then()
            .statusCode(204)
    }

    private fun saveMember(memberId: String, nickname: String, profileImage: String): MemberJpaEntity =
        createAndSaveMember(
            memberId = memberId,
            nickname = nickname,
            email = "$memberId@example.com",
            socialId = memberId,
            profileImage = profileImage
        )

    private fun saveNotification(notification: NotificationJpaEntity): Long =
        notificationJpaRepository.save(notification).id!!

    private companion object {
        const val LIST_PATH = "/api/v1/notifications"
        const val UNREAD_PATH = "/api/v1/notifications/unread"
        const val LEAVING_NICKNAME = "떠날발신자"
        const val LEAVING_PROFILE = "https://cdn.example.com/profile/leaving.png"
        const val STAYING_NICKNAME = "남는발신자"
        const val LEAVING_CONTENT = "떠날발신자님이 회원님의 피드에 댓글을 남겼습니다"
        const val STAYING_CONTENT = "남는발신자님이 회원님의 피드를 좋아합니다"
        const val RELATED_FEED_ID = 7001L
    }
}
