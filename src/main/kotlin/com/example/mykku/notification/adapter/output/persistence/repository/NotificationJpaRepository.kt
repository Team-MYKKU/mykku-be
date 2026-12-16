package com.example.mykku.notification.adapter.output.persistence.repository

import com.example.mykku.notification.adapter.output.persistence.entity.NotificationJpaEntity
import com.example.mykku.notification.domain.vo.NotificationType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
interface NotificationJpaRepository : JpaRepository<NotificationJpaEntity, Long> {

    @Query(
        "SELECT n FROM NotificationJpaEntity n " +
        "WHERE n.receiver.id = :receiverId " +
        "ORDER BY n.createdAt DESC"
    )
    fun findAllByReceiverId(
        @Param("receiverId") receiverId: Long,
        pageable: Pageable
    ): Page<NotificationJpaEntity>

    @Query(
        "SELECT n FROM NotificationJpaEntity n " +
        "WHERE n.receiver.id = :receiverId AND n.isRead = :isRead " +
        "ORDER BY n.createdAt DESC"
    )
    fun findAllByReceiverIdAndIsRead(
        @Param("receiverId") receiverId: Long,
        @Param("isRead") isRead: Boolean,
        pageable: Pageable
    ): Page<NotificationJpaEntity>

    @Query(
        "SELECT COUNT(n) FROM NotificationJpaEntity n " +
        "WHERE n.receiver.id = :receiverId AND n.isRead = :isRead"
    )
    fun countByReceiverIdAndIsRead(
        @Param("receiverId") receiverId: Long,
        @Param("isRead") isRead: Boolean
    ): Long

    @Modifying
    @Query(
        "UPDATE NotificationJpaEntity n SET n.isRead = true " +
        "WHERE n.receiver.id = :receiverId AND n.isRead = false"
    )
    fun markAllAsReadByReceiverId(@Param("receiverId") receiverId: Long): Int

    @Query(
        "SELECT CASE WHEN COUNT(n) > 0 THEN true ELSE false END FROM NotificationJpaEntity n " +
        "WHERE n.receiver.id = :receiverId AND n.sender.id = :senderId " +
        "AND n.type = :type AND n.relatedResourceId = :relatedResourceId"
    )
    fun existsSameNotification(
        @Param("receiverId") receiverId: Long,
        @Param("senderId") senderId: Long,
        @Param("type") type: NotificationType,
        @Param("relatedResourceId") relatedResourceId: Long
    ): Boolean

    @Query(
        "SELECT CASE WHEN COUNT(n) > 0 THEN true ELSE false END FROM NotificationJpaEntity n " +
        "WHERE n.receiver.id = :receiverId AND n.createdAt >= :since " +
        "AND (n.sender.id = :senderId OR (n.type = :type AND n.relatedResourceId = :relatedResourceId))"
    )
    fun existsRecentForPush(
        @Param("receiverId") receiverId: Long,
        @Param("senderId") senderId: Long?,
        @Param("type") type: NotificationType,
        @Param("relatedResourceId") relatedResourceId: Long?,
        @Param("since") since: LocalDateTime
    ): Boolean
}
