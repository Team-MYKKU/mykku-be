package com.example.mykku.notification.application.event

import com.example.mykku.config.NotificationAsyncConfig
import com.example.mykku.notification.application.dto.CreateNotificationCommand
import com.example.mykku.notification.application.port.input.SendNotificationUseCase
import com.example.mykku.notification.application.util.NotificationContentUtil
import com.example.mykku.notification.domain.vo.NotificationType
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Async
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

@Component
class NotificationEventListener(
    private val sendNotificationUseCase: SendNotificationUseCase
) {

    private val log = LoggerFactory.getLogger(NotificationEventListener::class.java)

    @Async(NotificationAsyncConfig.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun handleFeedLikedEvent(event: FeedLikedEvent) {
        if (event.feedAuthorId == event.likerId) {
            return
        }
        notifyAbsorbingFailure(event.feedId, event.likerId, event.feedAuthorId) { likeCommand(event) }
    }

    @Async(NotificationAsyncConfig.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun handleFeedCommentedEvent(event: FeedCommentedEvent) {
        if (event.feedAuthorId == event.commenterId) {
            return
        }
        notifyAbsorbingFailure(event.feedId, event.commenterId, event.feedAuthorId) { commentCommand(event) }
    }

    private fun notifyAbsorbingFailure(
        feedId: Long,
        senderId: Long,
        receiverId: Long,
        command: () -> CreateNotificationCommand
    ) {
        try {
            sendNotificationUseCase.createAndSendNotification(command())
        } catch (exception: Exception) {
            log.error(NOTIFY_FAILED, feedId, senderId, receiverId, exception)
        }
    }

    private fun likeCommand(event: FeedLikedEvent): CreateNotificationCommand =
        CreateNotificationCommand(
            type = NotificationType.FEED_LIKE,
            senderId = event.likerId,
            receiverId = event.feedAuthorId,
            content = "${event.likerNickname}님이 회원님의 피드를 좋아합니다.",
            relatedResourceId = event.feedId,
            relatedResourceType = RELATED_RESOURCE_TYPE
        )

    private fun commentCommand(event: FeedCommentedEvent): CreateNotificationCommand =
        CreateNotificationCommand(
            type = NotificationType.FEED_COMMENT,
            senderId = event.commenterId,
            receiverId = event.feedAuthorId,
            content = NotificationContentUtil.buildContent(
                "%s님이 회원님의 피드에 댓글을 남겼습니다: ",
                event.commentContent,
                event.commenterNickname
            ),
            relatedResourceId = event.feedId,
            relatedResourceType = RELATED_RESOURCE_TYPE
        )

    private companion object {
        const val RELATED_RESOURCE_TYPE = "FEED"
        const val NOTIFY_FAILED = "알림 생성·발송 실패, 이벤트를 발행한 요청과 무관하게 버립니다: feedId={}, senderId={}, receiverId={}"
    }
}
