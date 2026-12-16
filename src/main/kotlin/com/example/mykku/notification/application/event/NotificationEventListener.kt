package com.example.mykku.notification.application.event

import com.example.mykku.notification.application.dto.CreateNotificationCommand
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
        val authorId = event.feedAuthorId ?: return
        notifyUnlessExcluded(event.feedId, event.likerId, authorId, null) { likeCommand(event, authorId) }
    }

    @Async("notificationExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun handleFeedCommentedEvent(event: FeedCommentedEvent) {
        val authorId = event.feedAuthorId ?: return
        notifyUnlessExcluded(event.feedId, event.commenterId, authorId, event.parentCommentAuthorId) {
            commentCommand(event, authorId)
        }
    }

    private fun notifyUnlessExcluded(
        feedId: Long,
        senderId: Long,
        receiverId: Long,
        parentCommentAuthorId: Long?,
        command: () -> CreateNotificationCommand
    ) {
        try {
            if (isExcluded(senderId, receiverId, parentCommentAuthorId)) return
            sendNotificationUseCase.createAndSendNotification(command())
        } catch (exception: Exception) {
            log.error(NOTIFY_FAILED, feedId, senderId, receiverId, exception)
        }
    }

    private fun isExcluded(senderId: Long, receiverId: Long, parentCommentAuthorId: Long?): Boolean {
        if (senderId == receiverId) return true
        val hiddenMemberIds = notificationBlockFilterPort.getHiddenMemberIds(receiverId)
        val parentHidden = parentCommentAuthorId != null && parentCommentAuthorId in hiddenMemberIds
        return senderId in hiddenMemberIds || parentHidden
    }

    private fun likeCommand(event: FeedLikedEvent, receiverId: Long): CreateNotificationCommand =
        CreateNotificationCommand(
            type = NotificationType.FEED_LIKE,
            senderId = event.likerId,
            receiverId = receiverId,
            content = "${NotificationContentUtil.singleLineNickname(event.likerNickname)}님이 회원님의 피드를 좋아합니다.",
            relatedResourceId = event.feedId,
            relatedResourceType = RELATED_RESOURCE_TYPE,
            dedupe = true
        )

    private fun commentCommand(event: FeedCommentedEvent, receiverId: Long): CreateNotificationCommand {
        val nickname = NotificationContentUtil.singleLineNickname(event.commenterNickname)
        return CreateNotificationCommand(
            type = NotificationType.FEED_COMMENT,
            senderId = event.commenterId,
            receiverId = receiverId,
            content = NotificationContentUtil.buildContent(COMMENT_TEMPLATE, event.commentContent, nickname),
            relatedResourceId = event.feedId,
            relatedResourceType = RELATED_RESOURCE_TYPE,
            pushBody = "${nickname}님이 회원님의 피드에 댓글을 남겼습니다."
        )
    }

    private companion object {
        const val RELATED_RESOURCE_TYPE = "FEED"
        const val COMMENT_TEMPLATE = "%s님이 회원님의 피드에 댓글을 남겼습니다: "
        const val NOTIFY_FAILED = "알림 생성·발송 실패, 이벤트를 발행한 요청과 무관하게 버립니다: feedId={}, senderId={}, receiverId={}"
    }
}
