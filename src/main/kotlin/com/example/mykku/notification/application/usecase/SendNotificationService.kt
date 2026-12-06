package com.example.mykku.notification.application.usecase

import com.example.mykku.common.util.AfterCommit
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
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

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
        AfterCommit.run { submitPush(pushMessage) }

        val sender = command.senderId?.let { memberRepository.findById(MemberPk.of(it)) }
        return NotificationResult.from(savedNotification, sender?.nickname, sender?.profileImage)
    }

    private fun submitPush(message: PushMessage) {
        runCatching { pushNotificationPort.send(message) }
            .onFailure { log.warn(PUSH_NOT_SUBMITTED, message.receiverId, it.toString()) }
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

    private companion object {
        val log = LoggerFactory.getLogger(SendNotificationService::class.java)
        const val PUSH_NOT_SUBMITTED = "알림은 저장했지만 푸시 발송을 맡기지 못해 건너뜁니다: receiverId={}, error={}"
    }
}
