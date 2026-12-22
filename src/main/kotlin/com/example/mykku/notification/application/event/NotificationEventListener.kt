package com.example.mykku.notification.application.event

import com.example.mykku.notification.application.dto.CreateNotificationCommand
import com.example.mykku.notification.application.dto.FEED_RESOURCE_TYPE
import com.example.mykku.notification.application.port.input.SendNotificationUseCase
import com.example.mykku.notification.application.port.output.NotificationBlockFilterPort
import com.example.mykku.notification.application.util.NotificationContentUtil
import com.example.mykku.notification.domain.vo.NotificationType
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Async
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

@Component
class NotificationEventListener(
    private val sendNotificationUseCase: SendNotificationUseCase,
    private val notificationBlockFilterPort: NotificationBlockFilterPort
) {

    private val log = LoggerFactory.getLogger(NotificationEventListener::class.java)

    @Async("notificationExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun handleFeedLikedEvent(event: FeedLikedEvent) {
        val authorPk = event.feedAuthorPk ?: return
        notifyUnlessExcluded(event.feedId, event.likerPk, authorPk, null) { likeCommand(event, authorPk) }
    }

    @Async("notificationExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun handleFeedCommentedEvent(event: FeedCommentedEvent) {
        val authorPk = event.feedAuthorPk ?: return
        notifyUnlessExcluded(event.feedId, event.commenterPk, authorPk, event.parentCommentAuthorPk) {
            commentCommand(event, authorPk)
        }
    }

    private fun notifyUnlessExcluded(
        feedId: Long,
        senderPk: Long,
        receiverPk: Long,
        parentCommentAuthorPk: Long?,
        command: () -> CreateNotificationCommand
    ) {
        try {
            if (isExcluded(senderPk, receiverPk, parentCommentAuthorPk)) return
            sendNotificationUseCase.createAndSendNotification(command())
        } catch (exception: Exception) {
            log.error(NOTIFY_FAILED, feedId, senderPk, receiverPk, exception)
        }
    }

    private fun isExcluded(senderPk: Long, receiverPk: Long, parentCommentAuthorPk: Long?): Boolean {
        if (senderPk == receiverPk) return true
        val hiddenMemberPks = notificationBlockFilterPort.getHiddenMemberIds(receiverPk)
        val parentHidden = parentCommentAuthorPk != null && parentCommentAuthorPk in hiddenMemberPks
        return senderPk in hiddenMemberPks || parentHidden
    }

    private fun likeCommand(event: FeedLikedEvent, receiverPk: Long): CreateNotificationCommand =
        CreateNotificationCommand(
            type = NotificationType.FEED_LIKE,
            senderPk = event.likerPk,
            receiverPk = receiverPk,
            content = "${NotificationContentUtil.singleLineNickname(event.likerNickname)}님이 회원님의 피드를 좋아합니다.",
            relatedResourceId = event.feedId,
            relatedResourceType = FEED_RESOURCE_TYPE,
            dedupe = true,
            contentVisibility = event.contentVisibility
        )

    private fun commentCommand(event: FeedCommentedEvent, receiverPk: Long): CreateNotificationCommand {
        val nickname = NotificationContentUtil.singleLineNickname(event.commenterNickname)
        return CreateNotificationCommand(
            type = NotificationType.FEED_COMMENT,
            senderPk = event.commenterPk,
            receiverPk = receiverPk,
            content = NotificationContentUtil.buildContent(COMMENT_TEMPLATE, event.commentContent, nickname),
            relatedResourceId = event.feedId,
            relatedResourceType = FEED_RESOURCE_TYPE,
            pushBody = "${nickname}님이 회원님의 피드에 댓글을 남겼습니다.",
            contentVisibility = event.contentVisibility
        )
    }

    private companion object {
        const val COMMENT_TEMPLATE = "%s님이 회원님의 피드에 댓글을 남겼습니다: "
        const val NOTIFY_FAILED = "알림 생성·발송 실패, 이벤트를 발행한 요청과 무관하게 버립니다: feedId={}, senderId={}, receiverId={}"
    }
}
