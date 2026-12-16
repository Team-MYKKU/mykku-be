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
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime

@Service
class SendNotificationService(
    private val notificationRepository: NotificationRepository,
    private val notificationSettingRepository: NotificationSettingRepository,
    private val pushNotificationPort: PushNotificationPort,
    private val memberRepository: MemberRepository,
    private val clock: Clock
) : SendNotificationUseCase {

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    override fun createAndSendNotification(command: CreateNotificationCommand): NotificationResult? {
        if (isTurnedOffByReceiver(command)) return null
        val notification = newNotification(command)
        val senderId = command.senderId
        val sender = senderId?.let { memberRepository.findById(MemberPk.of(it)) }
        if (senderId != null && sender == null) return null
        if (isDuplicate(command)) return null

        val pushAllowed = !isWithinPushCooldown(command)
        val savedNotification = notificationRepository.save(notification)
        if (pushAllowed) submitPushAfterCommit(PushMessage.from(command))

        return NotificationResult.from(savedNotification, sender?.nickname, sender?.profileImage)
    }

    private fun isTurnedOffByReceiver(command: CreateNotificationCommand): Boolean {
        val setting = notificationSettingRepository.findByMemberIdAndNotificationType(command.receiverId, command.type)
        return setting != null && !setting.isEnabled
    }

    private fun isDuplicate(command: CreateNotificationCommand): Boolean {
        if (!command.dedupe) return false
        val senderId = command.senderId ?: return false
        val relatedResourceId = command.relatedResourceId ?: return false
        return notificationRepository.existsSameNotification(
            receiverId = command.receiverId,
            senderId = senderId,
            type = command.type,
            relatedResourceId = relatedResourceId
        )
    }

    private fun isWithinPushCooldown(command: CreateNotificationCommand): Boolean =
        notificationRepository.existsRecentForPush(
            receiverId = command.receiverId,
            senderId = command.senderId,
            type = command.type,
            relatedResourceId = command.relatedResourceId,
            since = LocalDateTime.now(clock).minus(PUSH_COOLDOWN)
        )

    private fun submitPushAfterCommit(message: PushMessage) {
        AfterCommit.run { submitPush(message) }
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
        val PUSH_COOLDOWN: Duration = Duration.ofMinutes(10)
        const val PUSH_NOT_SUBMITTED = "알림은 저장했지만 푸시 발송을 맡기지 못해 건너뜁니다: receiverId={}, error={}"
    }
}
