package com.example.mykku.notification.application.port.output

import com.example.mykku.notification.domain.entity.Notification
import com.example.mykku.notification.domain.vo.NotificationId
import com.example.mykku.notification.domain.vo.NotificationType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import java.time.LocalDateTime

interface NotificationRepository {
    fun save(notification: Notification): Notification
    fun findById(id: NotificationId): Notification?
    fun findAllByReceiverId(receiverId: Long, pageable: Pageable): Page<Notification>
    fun findAllByReceiverIdAndIsRead(receiverId: Long, isRead: Boolean, pageable: Pageable): Page<Notification>
    fun countByReceiverIdAndIsRead(receiverId: Long, isRead: Boolean): Long
    fun markAllAsReadByReceiverId(receiverId: Long): Int
    fun delete(notification: Notification)
    fun existsSameNotification(
        receiverId: Long,
        senderId: Long,
        type: NotificationType,
        relatedResourceId: Long
    ): Boolean
    fun existsRecentForPush(
        receiverId: Long,
        senderId: Long?,
        type: NotificationType,
        relatedResourceId: Long?,
        since: LocalDateTime
    ): Boolean
}
