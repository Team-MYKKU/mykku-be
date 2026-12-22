package com.example.mykku.notification.adapter.output.push

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.spi.ILoggingEvent
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.notification.application.dto.CreateNotificationCommand
import com.example.mykku.notification.application.dto.PushMessage
import com.example.mykku.notification.application.port.output.FcmTokenRepository
import com.example.mykku.notification.domain.entity.FcmToken
import com.example.mykku.notification.domain.vo.NotificationType
import com.example.mykku.notification.support.FcmTestMessages.SentMulticast
import com.example.mykku.notification.support.FcmTestMessages.batch
import com.example.mykku.notification.support.FcmTestMessages.failure
import com.example.mykku.notification.support.FcmTestMessages.fcmToken
import com.example.mykku.notification.support.FcmTestMessages.sentMulticast
import com.example.mykku.notification.support.FcmTestMessages.success
import com.example.mykku.util.LogCapture
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.MessagingErrorCode
import com.google.firebase.messaging.MulticastMessage
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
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
@DisplayName("FCM 푸시 어댑터 - 주입한 FirebaseMessaging으로 500개씩 나눠 보내고 오류 코드별로 로그를 나눈다 (ARCH-15·OPS-13)")
class FcmPushNotificationAdapterTest {

    @Mock
    private lateinit var fcmTokenRepository: FcmTokenRepository

    @Mock
    private lateinit var firebaseMessaging: FirebaseMessaging

    @InjectMocks
    private lateinit var adapter: FcmPushNotificationAdapter

    @Test
    fun `등록한 토큰이 없으면 FCM을 부르지 않고 회원 PK로 INFO 한 줄만 남긴다`() {
        whenever(fcmTokenRepository.findAllByMemberId(RECEIVER_ID)).thenReturn(emptyList())

        val logs = capture { adapter.send(message()) }

        verifyNoInteractions(firebaseMessaging)
        assertThat(logs).isEqualTo(Captured(info = listOf("No FCM tokens found for member: $RECEIVER_ID")))
    }

    @Test
    fun `등록한 모든 기기 토큰에 한 번에 보내고 알림 타입 설명·본문과 data 세 키를 싣는다`() {
        stubTokens(listOf(PHONE, TABLET))
        whenever(firebaseMessaging.sendEachForMulticast(any())).thenReturn(batch(listOf(success(), success())))

        val logs = capture { adapter.send(message()) }

        assertThat(sentMessages()).containsExactly(
            SentMulticast(listOf(PHONE.token, TABLET.token), "피드 좋아요", CONTENT, DATA_WITH_FEED)
        )
        assertThat(logs).isEqualTo(Captured(info = listOf(sentLog(2, 2))))
    }

    @Test
    fun `관련 리소스가 없으면 data의 relatedResourceId·relatedResourceType은 빈 문자열이다`() {
        stubTokens(listOf(PHONE))
        whenever(firebaseMessaging.sendEachForMulticast(any())).thenReturn(batch(listOf(success())))

        adapter.send(PushMessage.from(command().copy(relatedResourceId = null, relatedResourceType = null)))

        assertThat(sentMessages().single().data)
            .isEqualTo(mapOf("type" to "FEED_LIKE", "relatedResourceId" to "", "relatedResourceType" to ""))
    }

    @Test
    fun `토큰이 501개면 등록 순서대로 500개와 1개로 나눠 두 번 보내고 묶음마다 INFO를 남긴다`() {
        val tokens = devices(501)
        stubTokens(tokens)
        answerAllSuccess()

        val logs = capture { adapter.send(message()) }

        val sent = sentMessages(calls = 2)
        assertThat(sent.map { it.tokens.size }).containsExactly(500, 1)
        assertThat(sent.flatMap { it.tokens }).isEqualTo(tokens.map { it.token })
        assertThat(sent.map { it.data }.distinct()).containsExactly(DATA_WITH_FEED)
        assertThat(logs).isEqualTo(Captured(info = listOf(sentLog(500, 500), sentLog(1, 1))))
    }

    @Test
    fun `토큰이 정확히 500개면 한 번에 보낸다`() {
        stubTokens(devices(500))
        answerAllSuccess()

        adapter.send(message())

        assertThat(sentMessages().single().tokens).hasSize(500)
    }

    @Test
    fun `한 묶음 호출이 예외를 던져도 다음 묶음은 보내고 예외는 회원 PK와 스택트레이스로 ERROR에만 남는다`() {
        stubTokens(devices(501))
        whenever(firebaseMessaging.sendEachForMulticast(any()))
            .thenThrow(IllegalStateException("FCM 연결 실패"))
            .thenReturn(batch(listOf(success())))

        val logs = capture { adapter.send(message()) }

        assertThat(sentMessages(calls = 2).map { it.tokens.size }).containsExactly(500, 1)
        assertThat(logs.error.map { it.formattedMessage }).containsExactly(MEMBER_FAILURE)
        assertThat(logs.error.single().throwableProxy.className).isEqualTo(IllegalStateException::class.java.name)
        assertThat(logs.info).containsExactly(sentLog(1, 1))
    }

    @ParameterizedTest(name = "{0} → {1}")
    @MethodSource("failureLevels")
    fun `기기 발송 실패는 오류 코드별 레벨로 기기마다 한 줄 남기고 deviceId·토큰 행 id만 담아 token 값은 남기지 않는다`(
        code: MessagingErrorCode?,
        level: Level,
        expected: String
    ) {
        stubTokens(listOf(PHONE, TABLET))
        val failed = failure(code, NOT_FOUND_MESSAGE)
        whenever(firebaseMessaging.sendEachForMulticast(any())).thenReturn(batch(listOf(success(), failed)))

        val logs = capture { adapter.send(message()) }

        assertThat(logs.failures()).containsExactly(level to expected)
        assertThat(logs.info).containsExactly(sentLog(1, 2))
        assertThat(logs.all()).noneMatch { it.contains(TOKEN_MARK) }
    }

    @Test
    fun `FCM 호출이 예외를 던져도 밖으로 던지지 않고 회원 PK와 스택트레이스로 ERROR를 남긴다`() {
        stubTokens(listOf(PHONE))
        whenever(firebaseMessaging.sendEachForMulticast(any())).thenThrow(IllegalStateException("FCM 연결 실패"))

        val logs = capture { adapter.send(message()) }

        assertThat(logs.error.map { it.formattedMessage }).containsExactly(MEMBER_FAILURE)
        assertThat(logs.error.single().throwableProxy.className).isEqualTo(IllegalStateException::class.java.name)
        assertThat(logs.info + logs.warn).isEmpty()
    }

    private fun stubTokens(tokens: List<FcmToken>) {
        whenever(fcmTokenRepository.findAllByMemberId(RECEIVER_ID)).thenReturn(tokens)
    }

    private fun answerAllSuccess() {
        whenever(firebaseMessaging.sendEachForMulticast(any())).thenAnswer { invocation ->
            batch(List(sentMulticast(invocation.getArgument(0)).tokens.size) { success() })
        }
    }

    private fun sentMessages(calls: Int = 1): List<SentMulticast> {
        val captor = argumentCaptor<MulticastMessage>()
        verify(firebaseMessaging, times(calls)).sendEachForMulticast(captor.capture())
        return captor.allValues.map(::sentMulticast)
    }

    private fun capture(block: () -> Unit): Captured =
        LogCapture(FcmPushNotificationAdapter::class.java).use { logs ->
            block()
            Captured(logs.messages(Level.INFO), logs.events(Level.WARN), logs.events(Level.ERROR))
        }

    private fun message(): PushMessage = PushMessage.from(command())

    private fun command(): CreateNotificationCommand =
        CreateNotificationCommand(
            type = NotificationType.FEED_LIKE,
            senderPk = 9L,
            receiverPk = RECEIVER_ID,
            content = CONTENT,
            relatedResourceId = 42L,
            relatedResourceType = "FEED",
            contentVisibility = ContentVisibility.PUBLIC
        )

    private data class Captured(
        val info: List<String> = emptyList(),
        val warn: List<ILoggingEvent> = emptyList(),
        val error: List<ILoggingEvent> = emptyList()
    ) {
        fun failures(): List<Pair<Level, String>> = (warn + error).map { it.level to it.formattedMessage }

        fun all(): List<String> = info + (warn + error).map { it.formattedMessage }
    }

    companion object {
        private const val RECEIVER_ID = 7L
        private const val CONTENT = "보낸덕후님이 회원님의 피드를 좋아합니다."
        private const val MEMBER_FAILURE = "Failed to send FCM messages to member: $RECEIVER_ID"
        private const val NOT_FOUND_MESSAGE = "Requested entity was not found."
        private const val TOKEN_MARK = "fcm-secret-token"
        private const val TABLET_DEVICE = "tablet-device"
        private const val TABLET_TOKEN_ID = 2L
        private val PHONE = fcmToken(1L, RECEIVER_ID, "phone-device", "$TOKEN_MARK-phone")
        private val TABLET = fcmToken(TABLET_TOKEN_ID, RECEIVER_ID, TABLET_DEVICE, "$TOKEN_MARK-tablet")
        private val DATA_WITH_FEED =
            mapOf("type" to "FEED_LIKE", "relatedResourceId" to "42", "relatedResourceType" to "FEED")
        private const val TABLET_FIELDS = "receiverId=$RECEIVER_ID, deviceId=$TABLET_DEVICE, tokenId=$TABLET_TOKEN_ID"

        private fun sentLog(sent: Int, total: Int): String =
            "Successfully sent $sent/$total FCM messages to member: $RECEIVER_ID"

        private fun devices(count: Int): List<FcmToken> =
            (1..count).map { fcmToken(it.toLong(), RECEIVER_ID, "device-$it", "$TOKEN_MARK-$it") }

        private fun transient(code: MessagingErrorCode): String =
            "FCM 일시 오류로 이 기기에 보내지 못했습니다: $TABLET_FIELDS, code=$code"

        private fun unusable(code: MessagingErrorCode): String =
            "FCM이 이 기기 토큰을 더 쓸 수 없다고 응답했습니다(토큰 행은 그대로 둡니다): $TABLET_FIELDS, code=$code"

        private fun others(code: MessagingErrorCode?): String =
            "Failed to send FCM message to device: $TABLET_DEVICE, tokenId: $TABLET_TOKEN_ID, code: $code, " +
                "error: $NOT_FOUND_MESSAGE"

        @JvmStatic
        fun failureLevels(): List<Arguments> =
            listOf(MessagingErrorCode.UNAVAILABLE, MessagingErrorCode.INTERNAL, MessagingErrorCode.QUOTA_EXCEEDED)
                .map { Arguments.of(it, Level.WARN, transient(it)) } +
                listOf(MessagingErrorCode.UNREGISTERED, MessagingErrorCode.SENDER_ID_MISMATCH)
                    .map { Arguments.of(it, Level.WARN, unusable(it)) } +
                listOf(MessagingErrorCode.INVALID_ARGUMENT, MessagingErrorCode.THIRD_PARTY_AUTH_ERROR, null)
                    .map { Arguments.of(it, Level.ERROR, others(it)) }
    }
}
