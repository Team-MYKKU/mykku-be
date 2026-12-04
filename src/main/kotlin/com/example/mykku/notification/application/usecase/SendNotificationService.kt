package com.example.mykku.notification.application.usecase

import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.notification.application.dto.CreateNotificationCommand
import com.example.mykku.notification.application.dto.NotificationResult
import com.example.mykku.notification.application.dto.PushMessage
import com.example.mykku.notification.application.port.input.SendNotificationUseCase
import com.example.mykku.notification.application.port.output.NotificationRepository
import com.example.mykku.notification.application.port.output.NotificationSettingRepository
import com.example.mykku.notification.application.port.output.PushNotificationPort
import com.example.mykku.notification.domain.entity.Notification
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager

@Service
class SendNotificationService(
    private val notificationRepository: NotificationRepository,
    private val notificationSettingRepository: NotificationSettingRepository,
    private val pushNotificationPort: PushNotificationPort,
    private val memberRepository: MemberRepository
) : SendNotificationUseCase {

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    override fun createAndSendNotification(command: CreateNotificationCommand): NotificationResult? {
        val setting = notificationSettingRepository.findByMemberIdAndNotificationType(
            command.receiverId,
            command.type
        )
        if (setting != null && !setting.isEnabled) {
            return null
        }

        val savedNotification = notificationRepository.save(newNotification(command))

        val pushMessage = PushMessage.from(command)
        afterCommit { pushNotificationPort.send(pushMessage) }

        val sender = command.senderId?.let { memberRepository.findById(MemberPk.of(it)) }
        return NotificationResult.from(savedNotification, sender?.nickname, sender?.profileImage)
    }

    private fun newNotification(command: CreateNotificationCommand): Notification =
        Notification.create(
            type = command.type,
            senderId = command.senderId,
            receiverId = command.receiverId,
            content = command.content,
            relatedResourceId = command.relatedResourceId,
            relatedResourceType = command.relatedResourceType
        )

    private fun afterCommit(action: () -> Unit) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return action()
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() = action()
        })
    }
}
