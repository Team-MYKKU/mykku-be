package com.example.mykku.notification.adapter.output.persistence

import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import com.example.mykku.notification.adapter.output.persistence.entity.NotificationJpaEntity
import com.example.mykku.notification.adapter.output.persistence.repository.NotificationJpaRepository
import com.example.mykku.notification.application.port.output.NotificationRepository
import com.example.mykku.notification.domain.entity.Notification
import com.example.mykku.notification.domain.vo.NotificationId
import com.example.mykku.notification.domain.vo.NotificationType
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
class NotificationRepositoryAdapter(
    private val notificationJpaRepository: NotificationJpaRepository,
    private val memberJpaRepository: MemberJpaRepository
) : NotificationRepository {

    override fun save(notification: Notification): Notification {
        val receiverEntity = memberJpaRepository.findById(notification.receiverPk)
            .orElseThrow { IllegalArgumentException("Receiver not found: ${notification.receiverPk}") }

        val senderEntity = notification.senderPk?.let { senderPk ->
            memberJpaRepository.findById(senderPk).orElse(null)
        }

        val entity = if (notification.id != null) {
            existingEntityWithReadState(notification, notification.id)
        } else {
            NotificationJpaEntity.fromDomain(notification, senderEntity, receiverEntity)
        }

        return notificationJpaRepository.save(entity).toDomain()
    }

    private fun existingEntityWithReadState(notification: Notification, id: NotificationId): NotificationJpaEntity {
        val existingEntity = notificationJpaRepository.findById(id.value)
            .orElseThrow { IllegalArgumentException("Notification not found: ${id.value}") }
        if (notification.isRead) {
            existingEntity.markAsRead()
        }
        return existingEntity
    }

    override fun findById(id: NotificationId): Notification? {
        return notificationJpaRepository.findById(id.value)
            .map { it.toDomain() }
            .orElse(null)
    }

    override fun findAllByReceiverId(receiverPk: Long, pageable: Pageable): Page<Notification> {
        return notificationJpaRepository.findAllByReceiverId(receiverPk, pageable)
            .map { it.toDomain() }
    }

    override fun findAllByReceiverIdAndIsRead(
        receiverPk: Long,
        isRead: Boolean,
        pageable: Pageable
    ): Page<Notification> {
        return notificationJpaRepository.findAllByReceiverIdAndIsRead(receiverPk, isRead, pageable)
            .map { it.toDomain() }
    }

    override fun countByReceiverIdAndIsRead(receiverPk: Long, isRead: Boolean): Long {
        return notificationJpaRepository.countByReceiverIdAndIsRead(receiverPk, isRead)
    }

    override fun markAllAsReadByReceiverId(receiverPk: Long): Int {
        return notificationJpaRepository.markAllAsReadByReceiverId(receiverPk)
    }

    override fun delete(notification: Notification) {
        notification.id?.let { id ->
            notificationJpaRepository.deleteById(id.value)
        }
    }

    override fun existsSameNotification(
        receiverPk: Long,
        senderPk: Long,
        type: NotificationType,
        relatedResourceId: Long
    ): Boolean =
        notificationJpaRepository.findSameNotificationIds(receiverPk, senderPk, type, relatedResourceId, FIRST_ROW)
            .isNotEmpty()

    override fun existsRecentForPush(
        receiverPk: Long,
        senderPk: Long?,
        type: NotificationType,
        relatedResourceId: Long?,
        since: LocalDateTime
    ): Boolean =
        notificationJpaRepository.findRecentForPushIds(receiverPk, senderPk, type, relatedResourceId, since, FIRST_ROW)
            .isNotEmpty()

    private companion object {
        val FIRST_ROW: Pageable = PageRequest.of(0, 1)
    }
}
