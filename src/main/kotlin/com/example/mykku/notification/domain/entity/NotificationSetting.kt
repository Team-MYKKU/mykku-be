package com.example.mykku.notification.domain.entity

import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.time.DomainClock
import com.example.mykku.notification.domain.vo.NotificationSettingId
import com.example.mykku.notification.domain.vo.NotificationType
import java.time.LocalDateTime

class NotificationSetting private constructor(
    val id: NotificationSettingId?,
    val memberPk: Long,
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
            memberPk: Long,
            notificationType: NotificationType,
            isEnabled: Boolean = true
        ): NotificationSetting {
            val now = DomainClock.now()
            return NotificationSetting(
                id = null,
                memberPk = memberPk,
                notificationType = notificationType,
                _isEnabled = isEnabled,
                createdAt = now,
                updatedAt = now
            )
        }

        fun reconstitute(
            id: NotificationSettingId,
            memberPk: Long,
            notificationType: NotificationType,
            isEnabled: Boolean,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): NotificationSetting {
            return NotificationSetting(
                id = id,
                memberPk = memberPk,
                notificationType = notificationType,
                _isEnabled = isEnabled,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }

        fun createDefaultSettings(memberPk: Long): List<NotificationSetting> {
            return NotificationType.entries.map { type ->
                create(memberPk, type, true)
            }
        }
    }

    fun requireId(): NotificationSettingId = requirePersistedId(id, "NotificationSetting")
}
