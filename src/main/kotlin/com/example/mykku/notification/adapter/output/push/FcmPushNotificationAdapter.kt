package com.example.mykku.notification.adapter.output.push

import com.example.mykku.config.NotificationAsyncConfig
import com.example.mykku.notification.application.dto.PushMessage
import com.example.mykku.notification.application.port.output.FcmTokenRepository
import com.example.mykku.notification.application.port.output.PushNotificationPort
import com.example.mykku.notification.domain.entity.FcmToken
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.MessagingErrorCode
import com.google.firebase.messaging.MulticastMessage
import com.google.firebase.messaging.Notification
import com.google.firebase.messaging.SendResponse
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
            log.info(NO_TOKENS, message.receiverId)
            return
        }
        tokens.chunked(MAX_TOKENS_PER_MULTICAST).forEach { sendChunk(message, it) }
    }

    private fun sendChunk(message: PushMessage, chunk: List<FcmToken>) {
        try {
            val response = firebaseMessaging.sendEachForMulticast(multicast(message, chunk))
            log.info(SENT, response.successCount, chunk.size, message.receiverId)
            response.responses.forEachIndexed { index, result -> logFailure(message.receiverId, chunk[index], result) }
        } catch (exception: Exception) {
            log.error(CHUNK_FAILED, message.receiverId, exception)
        }
    }

    private fun multicast(message: PushMessage, chunk: List<FcmToken>): MulticastMessage =
        MulticastMessage.builder()
            .addAllTokens(chunk.map { it.token })
            .setNotification(Notification.builder().setTitle(message.title).setBody(message.body).build())
            .putAllData(message.data)
            .build()

    private fun logFailure(receiverId: Long, token: FcmToken, result: SendResponse) {
        if (result.isSuccessful) return
        val code = result.exception?.messagingErrorCode
        when (code) {
            MessagingErrorCode.UNAVAILABLE, MessagingErrorCode.INTERNAL, MessagingErrorCode.QUOTA_EXCEEDED ->
                log.warn(TRANSIENT_FAILURE, receiverId, token.deviceId, token.id?.value, code)
            MessagingErrorCode.UNREGISTERED, MessagingErrorCode.SENDER_ID_MISMATCH ->
                log.warn(UNUSABLE_TOKEN, receiverId, token.deviceId, token.id?.value, code)
            else -> log.error(DEVICE_FAILED, token.deviceId, token.id?.value, code, result.exception?.message)
        }
    }

    private companion object {
        const val MAX_TOKENS_PER_MULTICAST = 500
        const val NO_TOKENS = "No FCM tokens found for member: {}"
        const val SENT = "Successfully sent {}/{} FCM messages to member: {}"
        const val CHUNK_FAILED = "Failed to send FCM messages to member: {}"
        const val DEVICE_FAILED = "Failed to send FCM message to device: {}, tokenId: {}, code: {}, error: {}"
        const val TRANSIENT_FAILURE =
            "FCM 일시 오류로 이 기기에 보내지 못했습니다: receiverId={}, deviceId={}, tokenId={}, code={}"
        const val UNUSABLE_TOKEN =
            "FCM이 이 기기 토큰을 더 쓸 수 없다고 응답했습니다(토큰 행은 그대로 둡니다): " +
                "receiverId={}, deviceId={}, tokenId={}, code={}"
    }
}
