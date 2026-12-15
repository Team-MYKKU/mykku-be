package com.example.mykku.notification.domain.entity

import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.time.DomainClock
import com.example.mykku.notification.domain.vo.NotificationSettingId
import com.example.mykku.notification.domain.vo.NotificationType
import java.time.LocalDateTime

class NotificationSetting private constructor(
    val id: NotificationSettingId?,
    val memberId: Long,
    val notificationType: NotificationType,
    private var _isEnabled: Boolean,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {
    val isEnabled: Boolean
        get() = _isEnabled

    fun updateEnabled(enabled: Boolean) {
        _isEnabled = enabled
    }

    companion object {
        fun create(
            memberId: Long,
            notificationType: NotificationType,
            isEnabled: Boolean = true
        ): NotificationSetting {
            val now = DomainClock.now()
            return NotificationSetting(
                id = null,
                memberId = memberId,
                notificationType = notificationType,
                _isEnabled = isEnabled,
                createdAt = now,
                updatedAt = now
            )
        }

        fun reconstitute(
            id: NotificationSettingId,
            memberId: Long,
            notificationType: NotificationType,
            isEnabled: Boolean,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): NotificationSetting {
            return NotificationSetting(
                id = id,
                memberId = memberId,
                notificationType = notificationType,
                _isEnabled = isEnabled,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }

        fun createDefaultSettings(memberId: Long): List<NotificationSetting> {
            return NotificationType.entries.map { type ->
                create(memberId, type, true)
            }
        }
    }

    fun requireId(): NotificationSettingId = requirePersistedId(id, "NotificationSetting")
}
