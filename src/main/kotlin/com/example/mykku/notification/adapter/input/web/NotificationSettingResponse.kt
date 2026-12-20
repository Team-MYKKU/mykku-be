package com.example.mykku.notification.adapter.input.web

import com.example.mykku.notification.application.dto.NotificationSettingResult
import com.example.mykku.notification.domain.vo.NotificationType

data class NotificationSettingResponse(
    val id: Long,
    val notificationType: NotificationType,
    val isEnabled: Boolean
) {
    companion object {
        fun from(result: NotificationSettingResult): NotificationSettingResponse {
            return NotificationSettingResponse(
                id = result.id,
                notificationType = result.notificationType,
                isEnabled = result.isEnabled
            )
        }
    }
}
