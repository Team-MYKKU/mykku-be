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
    fun findAllByReceiverId(receiverPk: Long, pageable: Pageable): Page<Notification>
    fun findAllByReceiverIdAndIsRead(receiverPk: Long, isRead: Boolean, pageable: Pageable): Page<Notification>
    fun countByReceiverIdAndIsRead(receiverPk: Long, isRead: Boolean): Long
    fun markAllAsReadByReceiverId(receiverPk: Long): Int
    fun delete(notification: Notification)
    fun existsSameNotification(
        receiverPk: Long,
        senderPk: Long,
        type: NotificationType,
        relatedResourceId: Long
    ): Boolean
    fun existsRecentForPush(
        receiverPk: Long,
        senderPk: Long?,
        type: NotificationType,
        relatedResourceId: Long?,
        since: LocalDateTime
    ): Boolean
}
