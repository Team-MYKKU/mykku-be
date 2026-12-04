package com.example.mykku.notification.application.usecase

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.spi.ILoggingEvent
import com.example.mykku.notification.application.dto.CreateNotificationCommand
import com.example.mykku.notification.application.port.output.FcmTokenRepository
import com.example.mykku.notification.domain.vo.NotificationType
import com.example.mykku.notification.support.FcmTestMessages.SentMulticast
import com.example.mykku.notification.support.FcmTestMessages.batch
import com.example.mykku.notification.support.FcmTestMessages.failure
import com.example.mykku.notification.support.FcmTestMessages.fcmToken
import com.example.mykku.notification.support.FcmTestMessages.sentMulticast
import com.example.mykku.notification.support.FcmTestMessages.success
import com.example.mykku.util.LogCapture
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.MessagingErrorCode
import com.google.firebase.messaging.MulticastMessage
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.Mockito
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
@DisplayName("FCM 발송기 현재 동작 - 등록 기기 전체에 한 번에 보내는 메시지 형식, 실패 로그, 예외 삼킴 (ARCH-15·OPS-12·OPS-13 이전)")
class FcmNotificationSenderTest {

    @Mock
    private lateinit var fcmTokenRepository: FcmTokenRepository

    @Mock
    private lateinit var firebaseMessaging: FirebaseMessaging

    @InjectMocks
    private lateinit var sender: FcmNotificationSender

    @Test
    fun `등록한 토큰이 없으면 FCM을 부르지 않고 회원 PK로 INFO 한 줄만 남긴다`() {
        whenever(fcmTokenRepository.findAllByMemberId(RECEIVER_ID)).thenReturn(emptyList())

        val logs = capture { sender.send(command()) }

        verifyNoInteractions(firebaseMessaging)
        assertThat(logs).isEqualTo(Captured(info = listOf("No FCM tokens found for member: $RECEIVER_ID")))
    }

    @Test
    fun `등록한 모든 기기 토큰에 한 번에 보내고 알림 타입 설명·본문과 data 세 키를 싣는다`() {
        stubTokens(PHONE, TABLET)
        whenever(firebaseMessaging.sendEachForMulticast(any())).thenReturn(batch(listOf(success(), success())))

        val logs = capture { sendWithFirebaseMessaging(command()) }

        assertThat(sentMessages()).containsExactly(
            SentMulticast(listOf(PHONE_TOKEN, TABLET_TOKEN), "피드 좋아요", CONTENT, DATA_WITH_FEED)
        )
        assertThat(logs).isEqualTo(Captured(info = listOf(SENT_TO_ALL)))
    }

    @Test
    fun `관련 리소스가 없으면 data의 relatedResourceId·relatedResourceType은 빈 문자열이다`() {
        stubTokens(PHONE)
        whenever(firebaseMessaging.sendEachForMulticast(any())).thenReturn(batch(listOf(success())))

        sendWithFirebaseMessaging(command().copy(relatedResourceId = null, relatedResourceType = null))

        assertThat(sentMessages().single().data)
            .isEqualTo(mapOf("type" to "FEED_LIKE", "relatedResourceId" to "", "relatedResourceType" to ""))
    }

    @Test
    fun `일부 기기 발송이 실패하면 실패한 기기의 deviceId로 ERROR 한 줄씩 남기고 token 값은 남기지 않는다`() {
        stubTokens(PHONE, TABLET)
        val failed = failure(MessagingErrorCode.UNREGISTERED, NOT_FOUND_MESSAGE)
        whenever(firebaseMessaging.sendEachForMulticast(any())).thenReturn(batch(listOf(success(), failed)))

        val logs = capture { sendWithFirebaseMessaging(command()) }

        assertThat(logs.error.map { it.formattedMessage })
            .containsExactly("Failed to send FCM message to device: $TABLET_DEVICE, error: $NOT_FOUND_MESSAGE")
        assertThat(logs.all()).noneMatch { it.contains(TOKEN_MARK) }
    }

    @Test
    fun `FCM 호출이 예외를 던져도 밖으로 던지지 않고 회원 PK와 스택트레이스로 ERROR를 남긴다`() {
        stubTokens(PHONE)
        whenever(firebaseMessaging.sendEachForMulticast(any())).thenThrow(IllegalStateException("FCM 연결 실패"))

        val logs = capture { sendWithFirebaseMessaging(command()) }

        assertThat(logs.error.map { it.formattedMessage }).containsExactly(MEMBER_FAILURE)
        assertThat(logs.error.single().throwableProxy.className).isEqualTo(IllegalStateException::class.java.name)
        assertThat(logs.info + logs.warn).isEmpty()
    }

    @Test
    fun `FirebaseApp이 초기화되지 않았으면 getInstance 예외를 삼키고 스택트레이스가 붙은 ERROR를 남긴다`() {
        assertThat(FirebaseApp.getApps()).isEmpty()
        stubTokens(PHONE)

        val logs = capture { sender.send(command()) }

        assertThat(logs.error.map { it.formattedMessage }).containsExactly(MEMBER_FAILURE)
        assertThat(logs.error.single().throwableProxy.className).isEqualTo(IllegalStateException::class.java.name)
        assertThat(logs.info + logs.warn).isEmpty()
    }

    private fun stubTokens(vararg devices: Pair<String, String>) {
        val tokens = devices.mapIndexed { index, (deviceId, token) ->
            fcmToken(index + 1L, RECEIVER_ID, deviceId, token)
        }
        whenever(fcmTokenRepository.findAllByMemberId(RECEIVER_ID)).thenReturn(tokens)
    }

    private fun sendWithFirebaseMessaging(command: CreateNotificationCommand) {
        Mockito.mockStatic(FirebaseMessaging::class.java).use { mocked ->
            mocked.`when`<FirebaseMessaging> { FirebaseMessaging.getInstance() }.thenReturn(firebaseMessaging)
            sender.send(command)
        }
    }

    private fun sentMessages(): List<SentMulticast> {
        val captor = argumentCaptor<MulticastMessage>()
        verify(firebaseMessaging).sendEachForMulticast(captor.capture())
        return captor.allValues.map(::sentMulticast)
    }

    private fun capture(block: () -> Unit): Captured =
        LogCapture(FcmNotificationSender::class.java).use { logs ->
            block()
            Captured(logs.messages(Level.INFO), logs.messages(Level.WARN), logs.events(Level.ERROR))
        }

    private fun command(): CreateNotificationCommand =
        CreateNotificationCommand(
            type = NotificationType.FEED_LIKE,
            senderId = 9L,
            receiverId = RECEIVER_ID,
            content = CONTENT,
            relatedResourceId = 42L,
            relatedResourceType = "FEED"
        )

    private data class Captured(
        val info: List<String> = emptyList(),
        val warn: List<String> = emptyList(),
        val error: List<ILoggingEvent> = emptyList()
    ) {
        fun all(): List<String> = info + warn + error.map { it.formattedMessage }
    }

    private companion object {
        const val RECEIVER_ID = 7L
        const val CONTENT = "보낸덕후님이 회원님의 피드를 좋아합니다."
        const val MEMBER_FAILURE = "Failed to send FCM messages to member: $RECEIVER_ID"
        const val SENT_TO_ALL = "Successfully sent 2/2 FCM messages to member: $RECEIVER_ID"
        const val NOT_FOUND_MESSAGE = "Requested entity was not found."
        const val TOKEN_MARK = "fcm-secret-token"
        const val PHONE_DEVICE = "phone-device"
        const val TABLET_DEVICE = "tablet-device"
        const val PHONE_TOKEN = "$TOKEN_MARK-phone"
        const val TABLET_TOKEN = "$TOKEN_MARK-tablet"
        val PHONE = PHONE_DEVICE to PHONE_TOKEN
        val TABLET = TABLET_DEVICE to TABLET_TOKEN
        val DATA_WITH_FEED = mapOf("type" to "FEED_LIKE", "relatedResourceId" to "42", "relatedResourceType" to "FEED")
    }
}
