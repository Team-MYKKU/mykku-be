package com.example.mykku.notification.application.usecase

import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.notification.application.dto.GetNotificationsQuery
import com.example.mykku.notification.application.dto.GetUnreadCountQuery
import com.example.mykku.notification.application.dto.GetUnreadNotificationsQuery
import com.example.mykku.notification.application.dto.NotificationResult
import com.example.mykku.notification.application.port.input.GetNotificationsUseCase
import com.example.mykku.notification.application.port.output.NotificationRepository
import com.example.mykku.notification.domain.entity.Notification
import org.springframework.data.domain.Page
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetNotificationsUseCaseImpl(
    private val notificationRepository: NotificationRepository,
    private val memberRepository: MemberRepository
) : GetNotificationsUseCase {

    override fun getNotifications(query: GetNotificationsQuery): Page<NotificationResult> {
        val notifications = notificationRepository.findAllByReceiverId(query.memberPk, query.pageable)
        return toResults(notifications)
    }

    override fun getUnreadNotifications(query: GetUnreadNotificationsQuery): Page<NotificationResult> {
        val notifications = notificationRepository.findAllByReceiverIdAndIsRead(query.memberPk, false, query.pageable)
        return toResults(notifications)
    }

    override fun getUnreadCount(query: GetUnreadCountQuery): Long {
        return notificationRepository.countByReceiverIdAndIsRead(query.memberPk, false)
    }

    private fun toResults(notifications: Page<Notification>): Page<NotificationResult> {
        val senders = loadSenders(notifications.content)
        return notifications.map { notification ->
            val sender = notification.senderPk?.let { senders[it] }
            NotificationResult.from(notification, sender?.nickname, sender?.profileImage)
        }
    }

    private fun loadSenders(notifications: List<Notification>): Map<Long, Member> {
        val senderPks = notifications.mapNotNull { it.senderPk }.distinct().map { MemberPk.of(it) }
        if (senderPks.isEmpty()) return emptyMap()
        return memberRepository.findByIds(senderPks).associateBy { it.id.value }
    }
}
