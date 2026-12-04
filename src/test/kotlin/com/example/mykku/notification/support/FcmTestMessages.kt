package com.example.mykku.notification.support

import com.example.mykku.notification.domain.entity.FcmToken
import com.example.mykku.notification.domain.vo.FcmTokenId
import com.google.firebase.ErrorCode
import com.google.firebase.FirebaseException
import com.google.firebase.messaging.BatchResponse
import com.google.firebase.messaging.FirebaseMessagingException
import com.google.firebase.messaging.MessagingErrorCode
import com.google.firebase.messaging.MulticastMessage
import com.google.firebase.messaging.Notification
import com.google.firebase.messaging.SendResponse
import org.springframework.test.util.ReflectionTestUtils
import java.time.LocalDateTime

object FcmTestMessages {

    private val FIXED_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 15, 12, 0)

    data class SentMulticast(
        val tokens: List<String>,
        val title: String?,
        val body: String?,
        val data: Map<String, String>?
    )

    fun sentMulticast(message: MulticastMessage): SentMulticast {
        val notification = field<Notification?>(message, "notification")
        return SentMulticast(
            tokens = field(message, "tokens"),
            title = notification?.let { field(it, "title") },
            body = notification?.let { field(it, "body") },
            data = field(message, "data")
        )
    }

    fun fcmToken(id: Long, memberId: Long, deviceId: String, token: String): FcmToken =
        FcmToken.reconstitute(FcmTokenId.of(id), memberId, token, deviceId, "ANDROID", FIXED_TIME, FIXED_TIME)

    fun batch(responses: List<SendResponse>): BatchResponse = object : BatchResponse {
        override fun getResponses(): List<SendResponse> = responses
        override fun getSuccessCount(): Int = responses.count { it.isSuccessful }
        override fun getFailureCount(): Int = responses.count { !it.isSuccessful }
    }

    fun success(): SendResponse = invokeStatic(SendResponse::class.java, "fromMessageId", "projects/p15/messages/1")

    fun failure(code: MessagingErrorCode?, message: String): SendResponse =
        invokeStatic(SendResponse::class.java, "fromException", messagingException(code, message))

    private fun messagingException(code: MessagingErrorCode?, message: String): FirebaseMessagingException {
        val base = FirebaseException(ErrorCode.UNKNOWN, message, null)
        val factory = FirebaseMessagingException::class.java
            .getDeclaredMethod("withMessagingErrorCode", FirebaseException::class.java, MessagingErrorCode::class.java)
        return factory.apply { isAccessible = true }.invoke(null, base, code) as FirebaseMessagingException
    }

    private fun <T> invokeStatic(type: Class<T>, name: String, argument: Any): T {
        val method = type.declaredMethods.single { it.name == name }
        return type.cast(method.apply { isAccessible = true }.invoke(null, argument))
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(target: Any, name: String): T = ReflectionTestUtils.getField(target, name) as T
}
