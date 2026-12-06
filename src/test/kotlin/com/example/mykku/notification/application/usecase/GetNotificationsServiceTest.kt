package com.example.mykku.notification.application.usecase

import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.notification.application.dto.GetNotificationsQuery
import com.example.mykku.notification.application.dto.GetUnreadNotificationsQuery
import com.example.mykku.notification.application.port.output.NotificationRepository
import com.example.mykku.notification.domain.entity.Notification
import com.example.mykku.notification.domain.vo.NotificationId
import com.example.mykku.notification.domain.vo.NotificationType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("알림 목록 서비스 단위 테스트 (BUG-44)")
class GetNotificationsServiceTest {

    @Mock
    private lateinit var notificationRepository: NotificationRepository

    @Mock
    private lateinit var memberRepository: MemberRepository

    @InjectMocks
    private lateinit var getNotificationsService: GetNotificationsService

    @Test
    @DisplayName("알림 목록은 발신자를 중복 없이 모아 findByIds 한 번으로 읽고 다른 회원 조회는 부르지 않는다")
    fun `getNotifications - 발신자를 findByIds 한 번으로 읽는다`() {
        whenever(notificationRepository.findAllByReceiverId(RECEIVER_PK, PAGEABLE)).thenReturn(page())
        whenever(memberRepository.findByIds(SENDER_PKS)).thenReturn(listOf(member(30, null), member(20, "보낸이")))

        val result = getNotificationsService.getNotifications(GetNotificationsQuery(RECEIVER_PK, PAGEABLE))

        assertThat(result.content.map { Triple(it.id, it.senderNickname, it.senderProfileImage) }).containsExactly(
            Triple(1L, "보낸이", "https://cdn.example.com/20.png"),
            Triple(2L, null, null),
            Triple(3L, null, "https://cdn.example.com/30.png"),
            Triple(4L, "보낸이", "https://cdn.example.com/20.png"),
            Triple(5L, null, null)
        )
        verify(memberRepository).findByIds(SENDER_PKS)
        verifyNoMoreInteractions(memberRepository)
    }

    @Test
    @DisplayName("읽지 않은 알림 목록도 발신자를 findByIds 한 번으로 읽고 페이지 메타는 알림 페이지 그대로다")
    fun `getUnreadNotifications - 발신자를 findByIds 한 번으로 읽고 페이지 메타를 그대로 둔다`() {
        whenever(notificationRepository.findAllByReceiverIdAndIsRead(RECEIVER_PK, false, PAGEABLE)).thenReturn(page())
        whenever(memberRepository.findByIds(SENDER_PKS)).thenReturn(listOf(member(20, "보낸이")))

        val result = getNotificationsService.getUnreadNotifications(GetUnreadNotificationsQuery(RECEIVER_PK, PAGEABLE))

        assertThat(result.content.map { it.senderNickname }).containsExactly("보낸이", null, null, "보낸이", null)
        assertThat(result.totalElements).isEqualTo(TOTAL)
        assertThat(result.pageable).isEqualTo(PAGEABLE)
        verify(memberRepository).findByIds(SENDER_PKS)
        verifyNoMoreInteractions(memberRepository)
    }

    @Test
    @DisplayName("발신자가 있는 알림이 없으면 회원을 조회하지 않는다")
    fun `getNotifications - 발신자가 모두 없으면 회원을 조회하지 않는다`() {
        val noSender = PageImpl(listOf(notification(1, null)), PAGEABLE, 1)
        whenever(notificationRepository.findAllByReceiverId(RECEIVER_PK, PAGEABLE)).thenReturn(noSender)

        val result = getNotificationsService.getNotifications(GetNotificationsQuery(RECEIVER_PK, PAGEABLE))

        assertThat(result.content.map { it.senderNickname }).containsExactly(null)
        verifyNoInteractions(memberRepository)
    }

    private fun page(): PageImpl<Notification> {
        val senders = listOf(20L, null, 30L, 20L, 40L)
        return PageImpl(senders.mapIndexed { index, sender -> notification(index + 1L, sender) }, PAGEABLE, TOTAL)
    }

    private fun notification(id: Long, senderId: Long?): Notification =
        Notification.reconstitute(
            id = NotificationId.of(id),
            type = NotificationType.FEED_LIKE,
            senderId = senderId,
            receiverId = RECEIVER_PK,
            content = "알림 $id",
            isRead = false,
            relatedResourceId = 7,
            relatedResourceType = "FEED",
            createdAt = AT,
            updatedAt = AT
        )

    private fun member(id: Long, nickname: String?): Member =
        Member.reconstitute(
            id = id,
            memberId = "member$id",
            nickname = nickname,
            roleId = null,
            profileImage = "https://cdn.example.com/$id.png",
            provider = SocialProvider.GOOGLE,
            socialId = "social-$id",
            email = "member$id@example.com",
            password = null,
            emailVerified = false,
            createdAt = AT,
            updatedAt = AT
        )

    private companion object {
        const val RECEIVER_PK = 10L
        const val TOTAL = 25L
        val PAGEABLE: PageRequest = PageRequest.of(0, 5)
        val SENDER_PKS = listOf(MemberPk.of(20), MemberPk.of(30), MemberPk.of(40))
        val AT: LocalDateTime = LocalDateTime.of(2026, 11, 20, 10, 0)
    }
}
