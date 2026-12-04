package com.example.mykku.notification.adapter.output.push

import com.example.mykku.config.NotificationAsyncConfig
import com.example.mykku.notification.application.dto.PushMessage
import com.example.mykku.notification.application.port.output.FcmTokenRepository
import com.example.mykku.notification.application.port.output.PushNotificationPort
import com.example.mykku.notification.domain.entity.FcmToken
import com.google.firebase.messaging.BatchResponse
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.MulticastMessage
import com.google.firebase.messaging.Notification
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Async

open class FcmPushNotificationAdapter(
    private val fcmTokenRepository: FcmTokenRepository,
    private val firebaseMessaging: FirebaseMessaging
) : PushNotificationPort {

    private val log = LoggerFactory.getLogger(FcmPushNotificationAdapter::class.java)

    @Async(NotificationAsyncConfig.EXECUTOR_BEAN_NAME)
    override fun send(message: PushMessage) {
        val tokens = fcmTokenRepository.findAllByMemberId(message.receiverId)
        if (tokens.isEmpty()) {
            log.info("No FCM tokens found for member: {}", message.receiverId)
            return
        }

        try {
            val response = firebaseMessaging.sendEachForMulticast(multicast(message, tokens))
            log.info(SENT, response.successCount, tokens.size, message.receiverId)
            logFailures(response, tokens)
        } catch (exception: Exception) {
            log.error("Failed to send FCM messages to member: {}", message.receiverId, exception)
        }
    }

    private fun multicast(message: PushMessage, tokens: List<FcmToken>): MulticastMessage =
        MulticastMessage.builder()
            .addAllTokens(tokens.map { it.token })
            .setNotification(Notification.builder().setTitle(message.title).setBody(message.body).build())
            .putAllData(message.data)
            .build()

    private fun logFailures(response: BatchResponse, tokens: List<FcmToken>) {
        response.responses.forEachIndexed { index, sendResponse ->
            if (sendResponse.isSuccessful) return@forEachIndexed
            log.error(DEVICE_FAILED, tokens[index].deviceId, sendResponse.exception?.message)
        }
    }

    private companion object {
        const val SENT = "Successfully sent {}/{} FCM messages to member: {}"
        const val DEVICE_FAILED = "Failed to send FCM message to device: {}, error: {}"
    }
}
