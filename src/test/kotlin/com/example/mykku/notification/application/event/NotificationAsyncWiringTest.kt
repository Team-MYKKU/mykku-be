package com.example.mykku.notification.application.event

import com.example.mykku.config.NotificationAsyncConfig
import com.example.mykku.notification.adapter.output.push.FcmPushNotificationAdapter
import com.example.mykku.notification.application.dto.PushMessage
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.scheduling.annotation.Async
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

@DisplayName("알림 비동기 배선 - 리스너는 커밋 뒤 알림 전용 실행기에서, FCM 발송은 develop처럼 applicationTaskExecutor에서 돈다 (ARCH-14·ARCH-15)")
class NotificationAsyncWiringTest {

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = ["handleFeedLikedEvent", "handleFeedCommentedEvent"])
    fun `알림 리스너는 바깥 트랜잭션 커밋 뒤에 notificationExecutor에서 비동기로 돈다`(methodName: String) {
        val method = NotificationEventListener::class.java.declaredMethods.single { it.name == methodName }

        assertThat(method.getAnnotation(Async::class.java)?.value).isEqualTo(NotificationAsyncConfig.EXECUTOR_BEAN_NAME)
        assertThat(method.getAnnotation(TransactionalEventListener::class.java)?.phase)
            .isEqualTo(TransactionPhase.AFTER_COMMIT)
    }

    @Test
    fun `FCM 발송은 알림 생성과 다른 실행기인 applicationTaskExecutor에서 비동기로 돌아 푸시 지연이 알림 생성 큐를 막지 않는다`() {
        val method = FcmPushNotificationAdapter::class.java.getMethod("send", PushMessage::class.java)

        assertThat(method.getAnnotation(Async::class.java)?.value).isEqualTo("applicationTaskExecutor")
    }
}
