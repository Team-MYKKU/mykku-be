package com.example.mykku.notification.application.event

import com.example.mykku.notification.application.dto.CreateNotificationCommand
import com.example.mykku.notification.application.port.input.SendNotificationUseCase
import com.example.mykku.notification.domain.vo.NotificationType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions

@ExtendWith(MockitoExtension::class)
@DisplayName("알림 이벤트 리스너 단위 테스트")
class NotificationEventListenerTest {

    @Mock
    private lateinit var sendNotificationUseCase: SendNotificationUseCase

    @InjectMocks
    private lateinit var notificationEventListener: NotificationEventListener

    @Test
    @DisplayName("피드 좋아요 - 작성자가 자기 피드에 좋아요하면 알림을 만들지 않는다")
    fun `handleFeedLikedEvent - 피드 작성자와 좋아요한 회원이 같으면 createAndSendNotification을 부르지 않는다`() {
        notificationEventListener.handleFeedLikedEvent(FeedLikedEvent(FEED_ID, AUTHOR_ID, AUTHOR_ID, "작성덕후"))

        verifyNoInteractions(sendNotificationUseCase)
    }

    @Test
    @DisplayName("피드 좋아요 - 다른 회원이 좋아요하면 그 회원이 보내고 작성자가 받는 FEED_LIKE 알림을 만든다")
    fun `handleFeedLikedEvent - 다른 회원이 좋아요하면 FEED_LIKE command로 createAndSendNotification을 한 번 부른다`() {
        notificationEventListener.handleFeedLikedEvent(FeedLikedEvent(FEED_ID, AUTHOR_ID, ACTOR_ID, "좋아요덕후"))

        verify(sendNotificationUseCase).createAndSendNotification(
            CreateNotificationCommand(
                type = NotificationType.FEED_LIKE,
                senderId = ACTOR_ID,
                receiverId = AUTHOR_ID,
                content = "좋아요덕후님이 회원님의 피드를 좋아합니다.",
                relatedResourceId = FEED_ID,
                relatedResourceType = "FEED"
            )
        )
    }

    @Test
    @DisplayName("피드 댓글 - 작성자가 자기 피드에 댓글을 달면 알림을 만들지 않는다")
    fun `handleFeedCommentedEvent - 피드 작성자와 댓글 작성자가 같으면 createAndSendNotification을 부르지 않는다`() {
        notificationEventListener.handleFeedCommentedEvent(commentedEvent(AUTHOR_ID, "내 피드 댓글"))

        verifyNoInteractions(sendNotificationUseCase)
    }

    @Test
    @DisplayName("피드 댓글 - 다른 회원이 댓글을 달면 그 회원이 보내고 작성자가 받는 FEED_COMMENT 알림을 만든다")
    fun `handleFeedCommentedEvent - 다른 회원이 댓글을 달면 문구 뒤에 댓글을 붙인 FEED_COMMENT command를 넘긴다`() {
        notificationEventListener.handleFeedCommentedEvent(commentedEvent(ACTOR_ID, "멋진 사진이에요"))

        verify(sendNotificationUseCase).createAndSendNotification(
            CreateNotificationCommand(
                type = NotificationType.FEED_COMMENT,
                senderId = ACTOR_ID,
                receiverId = AUTHOR_ID,
                content = "${COMMENTER_NICKNAME}님이 회원님의 피드에 댓글을 남겼습니다: 멋진 사진이에요",
                relatedResourceId = FEED_ID,
                relatedResourceType = "FEED"
            )
        )
    }

    @Test
    @DisplayName("피드 댓글 - 문구와 댓글을 합쳐 500자를 넘으면 500자로 잘라 '...'로 끝낸 내용으로 알림을 만든다")
    fun `handleFeedCommentedEvent - 합계가 501자인 댓글이면 앞부분만 남기고 말줄임표로 끝나는 500자 content를 넘긴다`() {
        val prefix = "${COMMENTER_NICKNAME}님이 회원님의 피드에 댓글을 남겼습니다: "
        val comment = "가".repeat(MAX_CONTENT_LENGTH - prefix.length) + "나"

        notificationEventListener.handleFeedCommentedEvent(commentedEvent(ACTOR_ID, comment))

        val command = argumentCaptor<CreateNotificationCommand>()
            .apply { verify(sendNotificationUseCase).createAndSendNotification(capture()) }
            .firstValue
        assertThat(command.content).isEqualTo(prefix + "가".repeat(MAX_CONTENT_LENGTH - prefix.length - 3) + "...")
        assertThat(command.content).hasSize(MAX_CONTENT_LENGTH)
    }

    private fun commentedEvent(commenterId: Long, comment: String): FeedCommentedEvent =
        FeedCommentedEvent(
            feedId = FEED_ID,
            feedAuthorId = AUTHOR_ID,
            commenterId = commenterId,
            commenterNickname = COMMENTER_NICKNAME,
            commentContent = comment
        )

    private companion object {
        const val FEED_ID = 42L
        const val AUTHOR_ID = 7L
        const val ACTOR_ID = 9L
        const val COMMENTER_NICKNAME = "댓글덕후"
        const val MAX_CONTENT_LENGTH = 500
    }
}
