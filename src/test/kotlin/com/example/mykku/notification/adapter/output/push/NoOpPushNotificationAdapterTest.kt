package com.example.mykku.notification.adapter.output.push

import ch.qos.logback.classic.Level
import com.example.mykku.notification.application.dto.PushMessage
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow

@DisplayName("no-op 푸시 어댑터 - FirebaseApp 미초기화(test·local·빈 키 경로) 발송은 스택트레이스 없이 WARN 한 줄 뒤 건너뛴다 (OPS-12)")
class NoOpPushNotificationAdapterTest {

    @Test
    fun `발송 요청을 받으면 예외 없이 수신자 PK로 WARN 한 줄만 남기고 ERROR·스택트레이스를 남기지 않는다`() {
        LogCapture(NoOpPushNotificationAdapter::class.java).use { logs ->
            assertDoesNotThrow { NoOpPushNotificationAdapter().send(MESSAGE) }

            assertThat(logs.messages(Level.WARN))
                .containsExactly("FirebaseApp이 초기화되지 않아 FCM 푸시를 보내지 않고 건너뜁니다: receiverId=$RECEIVER_ID")
            assertThat(logs.events(Level.WARN).single().throwableProxy).isNull()
            assertThat(logs.events(Level.ERROR)).isEmpty()
        }
    }

    private companion object {
        const val RECEIVER_ID = 7L
        val MESSAGE = PushMessage(RECEIVER_ID, "피드 좋아요", "본문", mapOf("type" to "FEED_LIKE"))
    }
}
