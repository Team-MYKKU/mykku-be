package com.example.mykku.notification.domain.entity

import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.CommonException
import com.example.mykku.common.time.DomainClock
import com.example.mykku.notification.domain.vo.NotificationId
import com.example.mykku.notification.domain.vo.NotificationType
import java.time.LocalDateTime

class Notification private constructor(
    val id: NotificationId?,
    val type: NotificationType,
    val senderId: Long?,
    val receiverId: Long,
    val content: String,
    private var _isRead: Boolean,
    val relatedResourceId: Long?,
    val relatedResourceType: String?,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {
    val isRead: Boolean
        get() = _isRead

    fun markAsRead() {
        _isRead = true
    }

    companion object {
        private const val MAX_CONTENT_LENGTH = 500
        private const val CONTENT_TOO_LONG =
            "Notification content exceeds maximum length of $MAX_CONTENT_LENGTH characters"

        fun create(
            type: NotificationType,
            senderId: Long?,
            receiverId: Long,
            content: String,
            relatedResourceId: Long? = null,
            relatedResourceType: String? = null
        ): Notification {
            requireContentWithinLimit(content)

            val now = DomainClock.now()
            return Notification(
                id = null,
                type = type,
                senderId = senderId,
                receiverId = receiverId,
                content = content,
                _isRead = false,
                relatedResourceId = relatedResourceId,
                relatedResourceType = relatedResourceType,
                createdAt = now,
                updatedAt = now
            )
        }

        private fun requireContentWithinLimit(content: String) {
            if (content.length <= MAX_CONTENT_LENGTH) return
            throw CommonException(CommonErrorCode.INTERNAL_SERVER_ERROR, additionalMessage = CONTENT_TOO_LONG)
        }

        fun reconstitute(
            id: NotificationId,
            type: NotificationType,
            senderId: Long?,
            receiverId: Long,
            content: String,
            isRead: Boolean,
            relatedResourceId: Long?,
            relatedResourceType: String?,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): Notification {
            return Notification(
                id = id,
                type = type,
                senderId = senderId,
                receiverId = receiverId,
                content = content,
                _isRead = isRead,
                relatedResourceId = relatedResourceId,
                relatedResourceType = relatedResourceType,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }
    }

    fun requireId(): NotificationId = requirePersistedId(id, "Notification")
}
