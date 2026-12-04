package com.example.mykku.notification.adapter.output.push

import com.example.mykku.notification.application.dto.PushMessage
import com.example.mykku.notification.application.port.output.PushNotificationPort
import org.slf4j.LoggerFactory

class NoOpPushNotificationAdapter : PushNotificationPort {

    private val log = LoggerFactory.getLogger(NoOpPushNotificationAdapter::class.java)

    override fun send(message: PushMessage) {
        log.warn(SKIPPED, message.receiverId)
    }

    private companion object {
        const val SKIPPED = "FirebaseApp이 초기화되지 않아 FCM 푸시를 보내지 않고 건너뜁니다: receiverId={}"
    }
}
