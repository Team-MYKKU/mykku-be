package com.example.mykku.notification.application.event

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.spi.ILoggingEvent
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.notification.application.dto.CreateNotificationCommand
import com.example.mykku.notification.application.port.input.SendNotificationUseCase
import com.example.mykku.notification.application.port.output.NotificationBlockFilterPort
import com.example.mykku.notification.domain.vo.NotificationType
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
@DisplayName("알림 이벤트 리스너 단위 테스트")
class NotificationEventListenerTest {

    @Mock
    private lateinit var sendNotificationUseCase: SendNotificationUseCase

    @Mock
    private lateinit var notificationBlockFilterPort: NotificationBlockFilterPort

    @InjectMocks
    private lateinit var notificationEventListener: NotificationEventListener

    @Test
    @DisplayName("피드 좋아요 - 작성자가 자기 피드에 좋아요하면 알림을 만들지 않는다")
    fun `handleFeedLikedEvent - 피드 작성자와 좋아요한 회원이 같으면 createAndSendNotification을 부르지 않는다`() {
        notificationEventListener.handleFeedLikedEvent(FeedLikedEvent(
            FEED_ID, AUTHOR_ID, AUTHOR_ID, "작성덕후", contentVisibility = ContentVisibility.PUBLIC
        ))

        verifyNoInteractions(sendNotificationUseCase, notificationBlockFilterPort)
    }

    @Test
    @DisplayName("피드 좋아요 - 다른 회원이 좋아요하면 그 회원이 보내고 작성자가 받는 FEED_LIKE 알림을 만든다")
    fun `handleFeedLikedEvent - 다른 회원이 좋아요하면 FEED_LIKE command로 createAndSendNotification을 한 번 부른다`() {
        val event = FeedLikedEvent(FEED_ID, AUTHOR_ID, ACTOR_ID, "좋아요덕후", contentVisibility = ContentVisibility.PUBLIC)
        notificationEventListener.handleFeedLikedEvent(event)

        verify(sendNotificationUseCase).createAndSendNotification(
            CreateNotificationCommand(
                type = NotificationType.FEED_LIKE,
                senderPk = ACTOR_ID,
                receiverPk = AUTHOR_ID,
                content = "좋아요덕후님이 회원님의 피드를 좋아합니다.",
                relatedResourceId = FEED_ID,
                relatedResourceType = "FEED",
                dedupe = true,
                contentVisibility = ContentVisibility.PUBLIC
            )
        )
    }

    @Test
    @DisplayName("피드 댓글 - 작성자가 자기 피드에 댓글을 달면 알림을 만들지 않는다")
    fun `handleFeedCommentedEvent - 피드 작성자와 댓글 작성자가 같으면 createAndSendNotification을 부르지 않는다`() {
        notificationEventListener.handleFeedCommentedEvent(commentedEvent(AUTHOR_ID, "내 피드 댓글"))

        verifyNoInteractions(sendNotificationUseCase, notificationBlockFilterPort)
    }

    @Test
    @DisplayName("피드 댓글 - 다른 회원이 댓글을 달면 그 회원이 보내고 작성자가 받는 FEED_COMMENT 알림을 만든다")
    fun `handleFeedCommentedEvent - 다른 회원이 댓글을 달면 문구 뒤에 댓글을 붙인 FEED_COMMENT command를 넘긴다`() {
        notificationEventListener.handleFeedCommentedEvent(commentedEvent(ACTOR_ID, "멋진 사진이에요"))

        verify(sendNotificationUseCase).createAndSendNotification(
            CreateNotificationCommand(
                type = NotificationType.FEED_COMMENT,
                senderPk = ACTOR_ID,
                receiverPk = AUTHOR_ID,
                content = "${COMMENTER_NICKNAME}님이 회원님의 피드에 댓글을 남겼습니다: 멋진 사진이에요",
                relatedResourceId = FEED_ID,
                relatedResourceType = "FEED",
                pushBody = "${COMMENTER_NICKNAME}님이 회원님의 피드에 댓글을 남겼습니다.",
                contentVisibility = ContentVisibility.PUBLIC
            )
        )
    }

    @Test
    @DisplayName("푸시 본문 - 댓글 알림 푸시 본문에는 댓글 원문을 넣지 않고 좋아요 알림은 content를 그대로 쓴다 (명세 D23)")
    fun `댓글 명령의 pushBody는 원문 없는 문구이고 좋아요 명령의 pushBody는 null이다`() {
        notificationEventListener.handleFeedLikedEvent(likedEvent(ACTOR_ID))
        notificationEventListener.handleFeedCommentedEvent(commentedEvent(ACTOR_ID, "잠금 화면에 뜨면 안 되는 원문"))

        val commands = argumentCaptor<CreateNotificationCommand>()
            .apply { verify(sendNotificationUseCase, times(2)).createAndSendNotification(capture()) }
            .allValues
        assertThat(commands.map { it.pushBody })
            .containsExactly(null, "${COMMENTER_NICKNAME}님이 회원님의 피드에 댓글을 남겼습니다.")
    }

    @Test
    @DisplayName("문구 - 닉네임의 줄바꿈·탭 같은 제어 공백은 문구와 푸시 본문에서 한 칸 공백으로 바꾼다 (명세 D12)")
    fun `닉네임의 제어 공백을 한 칸 공백으로 바꿔 좋아요·댓글 문구와 댓글 푸시 본문을 만든다`() {
        notificationEventListener.handleFeedLikedEvent(likedEvent(ACTOR_ID).copy(likerNickname = CONTROL_NICKNAME))
        notificationEventListener.handleFeedCommentedEvent(
            commentedEvent(ACTOR_ID, "줄\n바꿈").copy(commenterNickname = CONTROL_NICKNAME)
        )

        val commands = argumentCaptor<CreateNotificationCommand>()
            .apply { verify(sendNotificationUseCase, times(2)).createAndSendNotification(capture()) }
            .allValues
        assertThat(commands.map { it.content }).containsExactly(
            "${SINGLE_LINE_NICKNAME}님이 회원님의 피드를 좋아합니다.",
            "${SINGLE_LINE_NICKNAME}님이 회원님의 피드에 댓글을 남겼습니다: 줄\n바꿈"
        )
        assertThat(commands.last().pushBody).isEqualTo("${SINGLE_LINE_NICKNAME}님이 회원님의 피드에 댓글을 남겼습니다.")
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

    @Test
    @DisplayName("중복 확인 - 다시 누른 좋아요는 같은 알림이 남아 있으면 만들지 않도록 좋아요 명령만 중복 확인을 요청한다")
    fun `좋아요 명령은 dedupe가 true이고 댓글 명령은 dedupe가 false다`() {
        notificationEventListener.handleFeedLikedEvent(likedEvent(ACTOR_ID))
        notificationEventListener.handleFeedCommentedEvent(commentedEvent(ACTOR_ID, "댓글"))

        val commands = argumentCaptor<CreateNotificationCommand>()
            .apply { verify(sendNotificationUseCase, times(2)).createAndSendNotification(capture()) }
            .allValues
        assertThat(commands.map { it.type to it.dedupe })
            .containsExactly(NotificationType.FEED_LIKE to true, NotificationType.FEED_COMMENT to false)
    }

    @Test
    @DisplayName("작성자 없음 - 탈퇴 등으로 피드 작성자가 없으면 좋아요·댓글 알림을 만들지 않고 차단도 조회하지 않는다")
    fun `feedAuthorPk가 null이면 두 이벤트 모두 createAndSendNotification과 차단 조회를 부르지 않는다`() {
        notificationEventListener.handleFeedLikedEvent(FeedLikedEvent(
            FEED_ID, null, ACTOR_ID, "좋아요덕후", contentVisibility = ContentVisibility.PUBLIC
        ))
        notificationEventListener.handleFeedCommentedEvent(commentedEvent(ACTOR_ID, "댓글").copy(feedAuthorPk = null))

        verifyNoInteractions(sendNotificationUseCase, notificationBlockFilterPort)
    }

    @Test
    @DisplayName("차단 - 작성자 기준 차단 관계(작성자가 차단했거나 작성자를 차단한 회원)의 좋아요·댓글이면 알림을 만들지 않는다")
    fun `발신자가 수신자의 getHiddenMemberIds에 있으면 두 이벤트 모두 createAndSendNotification을 부르지 않는다`() {
        whenever(notificationBlockFilterPort.getHiddenMemberIds(AUTHOR_ID)).thenReturn(setOf(OTHER_ID, ACTOR_ID))

        notificationEventListener.handleFeedLikedEvent(likedEvent(ACTOR_ID))
        notificationEventListener.handleFeedCommentedEvent(commentedEvent(ACTOR_ID, "댓글"))

        verifyNoInteractions(sendNotificationUseCase)
    }

    @Test
    @DisplayName("차단 - 작성자의 차단 관계에 다른 회원만 있으면 알림을 만든다")
    fun `발신자가 수신자의 getHiddenMemberIds에 없으면 createAndSendNotification을 부른다`() {
        whenever(notificationBlockFilterPort.getHiddenMemberIds(AUTHOR_ID)).thenReturn(setOf(OTHER_ID))

        notificationEventListener.handleFeedLikedEvent(likedEvent(ACTOR_ID))

        verify(sendNotificationUseCase).createAndSendNotification(any())
    }

    @Test
    @DisplayName("답글 - 부모 댓글 작성자가 작성자 기준 차단 관계면 그 스레드가 작성자에게 보이지 않으므로 알림을 만들지 않는다")
    fun `handleFeedCommentedEvent - 부모 댓글 작성자가 수신자의 숨김 집합에 있으면 알림을 만들지 않는다`() {
        whenever(notificationBlockFilterPort.getHiddenMemberIds(AUTHOR_ID)).thenReturn(setOf(OTHER_ID))

        notificationEventListener.handleFeedCommentedEvent(replyEvent(parentAuthorId = OTHER_ID))

        verifyNoInteractions(sendNotificationUseCase)
    }

    @Test
    @DisplayName("답글 - 부모 댓글 작성자가 차단 관계가 아니면 답글 작성자가 보내고 피드 작성자가 받는 알림을 만든다")
    fun `handleFeedCommentedEvent - 부모 댓글 작성자가 숨김 집합에 없으면 피드 작성자에게 알림을 만든다`() {
        whenever(notificationBlockFilterPort.getHiddenMemberIds(AUTHOR_ID)).thenReturn(setOf(UNRELATED_ID))

        notificationEventListener.handleFeedCommentedEvent(replyEvent(parentAuthorId = OTHER_ID))

        val command = argumentCaptor<CreateNotificationCommand>()
            .apply { verify(sendNotificationUseCase).createAndSendNotification(capture()) }
            .firstValue
        assertThat(command.senderPk to command.receiverPk).isEqualTo(ACTOR_ID to AUTHOR_ID)
    }

    @Test
    @DisplayName("차단 - 차단 조회가 예외를 던져도 밖으로 던지지 않고 ERROR 한 줄을 남기며 알림을 만들지 않는다")
    fun `getHiddenMemberIds가 던지면 예외를 삼키고 createAndSendNotification을 부르지 않는다`() {
        whenever(notificationBlockFilterPort.getHiddenMemberIds(AUTHOR_ID)).thenThrow(IllegalStateException("차단 조회 실패"))

        val errors = errorsWhile { notificationEventListener.handleFeedLikedEvent(likedEvent(ACTOR_ID)) }

        assertThat(errors.map { it.formattedMessage }).containsExactly(failureLog(ACTOR_ID))
        verifyNoInteractions(sendNotificationUseCase)
    }

    @Test
    @DisplayName("피드 좋아요 - 알림 생성·발송이 예외를 던져도 밖으로 던지지 않고 피드·발신자·수신자와 스택트레이스로 ERROR를 남긴다")
    fun `handleFeedLikedEvent - createAndSendNotification이 던지면 예외를 삼키고 ERROR 한 줄을 남긴다`() {
        whenever(sendNotificationUseCase.createAndSendNotification(any())).thenThrow(IllegalStateException("저장 실패"))

        val errors = errorsWhile { notificationEventListener.handleFeedLikedEvent(likedEvent(ACTOR_ID)) }

        assertThat(errors.map { it.formattedMessage }).containsExactly(failureLog(ACTOR_ID))
        assertThat(errors.single().throwableProxy.className).isEqualTo(IllegalStateException::class.java.name)
    }

    @Test
    @DisplayName("피드 댓글 - 알림 생성·발송이 예외를 던져도 밖으로 던지지 않고 피드·발신자·수신자와 스택트레이스로 ERROR를 남긴다")
    fun `handleFeedCommentedEvent - createAndSendNotification이 던지면 예외를 삼키고 ERROR 한 줄을 남긴다`() {
        whenever(sendNotificationUseCase.createAndSendNotification(any())).thenThrow(IllegalStateException("저장 실패"))

        val errors = errorsWhile { notificationEventListener.handleFeedCommentedEvent(commentedEvent(ACTOR_ID, "댓글")) }

        assertThat(errors.map { it.formattedMessage }).containsExactly(failureLog(ACTOR_ID))
        assertThat(errors.single().throwableProxy.className).isEqualTo(IllegalStateException::class.java.name)
    }

    private fun errorsWhile(handle: () -> Unit): List<ILoggingEvent> =
        LogCapture(NotificationEventListener::class.java).use { logs ->
            assertDoesNotThrow(handle)
            logs.events(Level.ERROR)
        }

    private fun failureLog(senderId: Long): String =
        "알림 생성·발송 실패, 이벤트를 발행한 요청과 무관하게 버립니다: feedId=$FEED_ID, senderId=$senderId, receiverId=$AUTHOR_ID"

    private fun likedEvent(likerId: Long): FeedLikedEvent = FeedLikedEvent(
        FEED_ID, AUTHOR_ID, likerId, "좋아요덕후", contentVisibility = ContentVisibility.PUBLIC
    )

    private fun commentedEvent(commenterId: Long, comment: String): FeedCommentedEvent =
        FeedCommentedEvent(
            feedId = FEED_ID,
            feedAuthorPk = AUTHOR_ID,
            commenterPk = commenterId,
            commenterNickname = COMMENTER_NICKNAME,
            commentContent = comment,
            contentVisibility = ContentVisibility.PUBLIC
        )

    private fun replyEvent(parentAuthorId: Long): FeedCommentedEvent =
        commentedEvent(ACTOR_ID, "답글").copy(parentCommentAuthorPk = parentAuthorId)

    private companion object {
        const val FEED_ID = 42L
        const val AUTHOR_ID = 7L
        const val ACTOR_ID = 9L
        const val OTHER_ID = 11L
        const val UNRELATED_ID = 13L
        const val COMMENTER_NICKNAME = "댓글덕후"
        const val CONTROL_NICKNAME = "가\t나\n다\r라\u000B마\u000C바 사"
        const val SINGLE_LINE_NICKNAME = "가 나 다 라 마 바 사"
        const val MAX_CONTENT_LENGTH = 500
    }
}
