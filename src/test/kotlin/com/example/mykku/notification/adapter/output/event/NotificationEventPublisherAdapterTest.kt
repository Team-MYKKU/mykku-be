package com.example.mykku.notification.adapter.output.event

import ch.qos.logback.classic.Level
import com.example.mykku.notification.application.event.CommunityNotificationEvent
import com.example.mykku.notification.application.event.FeedCommentedEvent
import com.example.mykku.notification.application.event.FeedLikedEvent
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.springframework.context.ApplicationEventPublisher

@ExtendWith(MockitoExtension::class)
@DisplayName("커뮤니티 알림 발행 어댑터 - 플래그와 받는 회원 허용 목록을 호출마다 읽어 발행 여부를 정한다 (명세 D18·D19)")
class NotificationEventPublisherAdapterTest {

    @Mock
    private lateinit var applicationEventPublisher: ApplicationEventPublisher

    private val properties = CommunityNotificationProperties()

    @Test
    fun `꺼져 있으면 받는 회원과 상관없이 발행하지 않는다`() {
        val adapter = adapter()

        adapter.publish(liked(RECEIVER_ID))
        adapter.publish(commented(RECEIVER_ID))

        verifyNoInteractions(applicationEventPublisher)
    }

    @Test
    fun `켜져 있고 허용 목록이 비면 작성자가 없는 이벤트까지 그대로 발행한다`() {
        properties.enabled = true
        val events = listOf(liked(RECEIVER_ID), commented(OTHER_RECEIVER_ID), liked(null))

        events.forEach(adapter()::publish)

        events.forEach { verify(applicationEventPublisher).publishEvent(it) }
    }

    @Test
    fun `켜져 있고 허용 목록에 받는 회원이 있으면 좋아요·댓글 이벤트를 발행한다`() {
        enableFor(RECEIVER_ID.toString(), OTHER_RECEIVER_ID.toString())
        val events = listOf(liked(RECEIVER_ID), commented(OTHER_RECEIVER_ID))

        events.forEach(adapter()::publish)

        events.forEach { verify(applicationEventPublisher).publishEvent(it) }
    }

    @Test
    fun `켜져 있어도 허용 목록에 없는 받는 회원과 작성자가 없는 이벤트는 발행하지 않는다`() {
        enableFor(RECEIVER_ID.toString())
        val adapter = adapter()

        adapter.publish(liked(OUTSIDER_ID))
        adapter.publish(commented(OUTSIDER_ID))
        adapter.publish(liked(null))

        verifyNoInteractions(applicationEventPublisher)
    }

    @Test
    fun `허용 목록의 앞뒤 공백과 빈 칸은 무시한다`() {
        enableFor(" $RECEIVER_ID ", "", " ")

        adapter().publish(liked(RECEIVER_ID))

        verify(applicationEventPublisher).publishEvent(liked(RECEIVER_ID))
    }

    @Test
    fun `허용 목록에 회원 PK가 아닌 값이 하나라도 있으면 켜져 있어도 아무에게도 발행하지 않는다`() {
        enableFor(RECEIVER_ID.toString(), "x")
        val adapter = adapter()

        adapter.publish(liked(RECEIVER_ID))
        adapter.publish(commented(OUTSIDER_ID))

        verifyNoInteractions(applicationEventPublisher)
    }

    @Test
    fun `설정 값을 캐시하지 않아 켬·끔과 허용 목록을 바꾸면 다음 호출부터 반영한다`() {
        val adapter = adapter()
        properties.enabled = true
        adapter.publish(liked(RECEIVER_ID))
        properties.receiverAllowlist = listOf(OTHER_RECEIVER_ID.toString())
        adapter.publish(liked(RECEIVER_ID))
        properties.enabled = false
        adapter.publish(liked(OTHER_RECEIVER_ID))

        verify(applicationEventPublisher).publishEvent(liked(RECEIVER_ID))
        verifyNoMoreInteractions(applicationEventPublisher)
    }

    @Test
    fun `생성 때 실제 설정 값을 INFO 한 줄로 남긴다`() {
        enableFor(RECEIVER_ID.toString(), OTHER_RECEIVER_ID.toString())

        val logs = LogCapture(NotificationEventPublisherAdapter::class.java).use { capture ->
            adapter()
            capture.messages(Level.INFO) to capture.messages(Level.WARN)
        }

        assertThat(logs.first).containsExactly("커뮤니티 알림 발행 설정: enabled=true, receiverAllowlist=[7, 11]")
        assertThat(logs.second).isEmpty()
    }

    @Test
    fun `허용 목록에 회원 PK가 아닌 값이 있으면 생성 때 그 값을 WARN 한 줄로 남긴다`() {
        enableFor(RECEIVER_ID.toString(), "x", "18a")

        val warnings = LogCapture(NotificationEventPublisherAdapter::class.java).use { capture ->
            adapter()
            capture.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly(
            "커뮤니티 알림 받는 회원 허용 목록에 회원 PK가 아닌 값이 있어 켜져 있어도 발행하지 않습니다: invalidEntries=[x, 18a]"
        )
    }

    private fun adapter(): NotificationEventPublisherAdapter =
        NotificationEventPublisherAdapter(properties, applicationEventPublisher)

    private fun enableFor(vararg receiverIds: String) {
        properties.enabled = true
        properties.receiverAllowlist = receiverIds.toList()
    }

    private fun liked(receiverId: Long?): CommunityNotificationEvent =
        FeedLikedEvent(FEED_ID, receiverId, SENDER_ID, "좋아요덕후")

    private fun commented(receiverId: Long?): CommunityNotificationEvent =
        FeedCommentedEvent(FEED_ID, receiverId, SENDER_ID, "댓글덕후", "멋져요")

    private companion object {
        const val FEED_ID = 42L
        const val SENDER_ID = 9L
        const val RECEIVER_ID = 7L
        const val OTHER_RECEIVER_ID = 11L
        const val OUTSIDER_ID = 13L
    }
}
