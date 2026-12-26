package com.example.mykku.notification.application.usecase

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.util.AfterCommit
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.notification.application.dto.CreateNotificationCommand
import com.example.mykku.notification.application.dto.FEED_RESOURCE_TYPE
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
class SendNotificationUseCaseImpl(
    private val notificationRepository: NotificationRepository,
    private val notificationSettingRepository: NotificationSettingRepository,
    private val pushNotificationPort: PushNotificationPort,
    private val memberRepository: MemberRepository,
    private val feedRepository: FeedRepository,
    private val clock: Clock
) : SendNotificationUseCase {

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    override fun createAndSendNotification(command: CreateNotificationCommand): NotificationResult? {
        if (isTurnedOffByReceiver(command)) return skip(command, SKIP_TURNED_OFF)
        val notification = newNotification(command)
        val senderPk = command.senderPk
        val sender = senderPk?.let { memberRepository.findById(MemberPk.of(it)) }
        if (senderPk != null && sender == null) return skip(command, SKIP_SENDER_GONE)
        if (isDuplicate(command)) return skip(command, SKIP_DUPLICATE)

        val pushAllowed = !isWithinPushCooldown(command)
        if (isHiddenFromReceiver(command)) return skip(command, SKIP_HIDDEN_CONTENT)
        val savedNotification = notificationRepository.save(notification)
        AfterCommit.run { afterSaved(command, savedNotification, pushAllowed) }

        return NotificationResult.from(savedNotification, sender?.nickname, sender?.profileImage)
    }

    private fun skip(command: CreateNotificationCommand, reason: String): NotificationResult? {
        log.info(NOT_CREATED, reason, command.type, command.senderPk, command.receiverPk, command.relatedResourceId)
        return null
    }

    private fun afterSaved(command: CreateNotificationCommand, saved: Notification, pushAllowed: Boolean) {
        val push = if (pushAllowed) submitPush(PushMessage.from(command)) else PUSH_DECISION_COOLDOWN
        val id = saved.requireId().value
        log.info(CREATED, command.type, command.senderPk, command.receiverPk, command.relatedResourceId, id, push)
    }

    private fun isTurnedOffByReceiver(command: CreateNotificationCommand): Boolean {
        val setting = notificationSettingRepository.findByMemberIdAndNotificationType(command.receiverPk, command.type)
        return setting != null && !setting.isEnabled
    }

    private fun isHiddenFromReceiver(command: CreateNotificationCommand): Boolean {
        val visibilities = listOfNotNull(command.contentVisibility, currentFeedVisibility(command))
        if (visibilities.all { ViewerScope.GENERAL.canSee(it) }) return false
        val receiver = memberRepository.findById(MemberPk.of(command.receiverPk)) ?: return true
        return !visibilities.all { receiver.viewerScope().canSee(it) }
    }

    private fun currentFeedVisibility(command: CreateNotificationCommand): ContentVisibility? {
        if (command.relatedResourceType != FEED_RESOURCE_TYPE) return null
        val feedId = command.relatedResourceId ?: return null
        return feedRepository.findBoardVisibilityById(FeedId.of(feedId))
    }

    private fun isDuplicate(command: CreateNotificationCommand): Boolean {
        if (!command.dedupe) return false
        val senderPk = command.senderPk ?: return false
        val relatedResourceId = command.relatedResourceId ?: return false
        return notificationRepository.existsSameNotification(
            receiverPk = command.receiverPk,
            senderPk = senderPk,
            type = command.type,
            relatedResourceId = relatedResourceId
        )
    }

    private fun isWithinPushCooldown(command: CreateNotificationCommand): Boolean =
        notificationRepository.existsRecentForPush(
            receiverPk = command.receiverPk,
            senderPk = command.senderPk,
            type = command.type,
            relatedResourceId = command.relatedResourceId,
            since = LocalDateTime.now(clock).minus(PUSH_COOLDOWN)
        )

    private fun submitPush(message: PushMessage): String =
        runCatching { pushNotificationPort.send(message) }
            .onFailure { log.warn(PUSH_NOT_SUBMITTED, message.receiverPk, it.toString()) }
            .fold(onSuccess = { PUSH_DECISION_SUBMITTED }, onFailure = { PUSH_DECISION_NOT_SUBMITTED })

    private fun newNotification(command: CreateNotificationCommand): Notification =
        Notification.create(
            type = command.type,
            senderPk = command.senderPk,
            receiverPk = command.receiverPk,
            content = command.content,
            relatedResourceId = command.relatedResourceId,
            relatedResourceType = command.relatedResourceType
        )

    private companion object {
        val log = LoggerFactory.getLogger(SendNotificationUseCaseImpl::class.java)
        val PUSH_COOLDOWN: Duration = Duration.ofMinutes(10)
        const val PUSH_NOT_SUBMITTED = "알림은 저장했지만 푸시 발송을 맡기지 못해 건너뜁니다: receiverId={}, error={}"
        const val CREATED =
            "알림을 저장했습니다: type={}, senderId={}, receiverId={}, relatedResourceId={}, notificationId={}, push={}"
        const val NOT_CREATED = "알림을 만들지 않습니다: reason={}, type={}, senderId={}, receiverId={}, relatedResourceId={}"
        const val SKIP_TURNED_OFF = "TURNED_OFF"
        const val SKIP_SENDER_GONE = "SENDER_GONE"
        const val SKIP_DUPLICATE = "DUPLICATE"
        const val SKIP_HIDDEN_CONTENT = "HIDDEN_CONTENT"
        const val PUSH_DECISION_SUBMITTED = "SUBMITTED"
        const val PUSH_DECISION_COOLDOWN = "COOLDOWN"
        const val PUSH_DECISION_NOT_SUBMITTED = "NOT_SUBMITTED"
    }
}
