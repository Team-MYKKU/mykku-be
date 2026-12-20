package com.example.mykku.notification.application.port.output

import com.example.mykku.notification.domain.entity.NotificationSetting
import com.example.mykku.notification.domain.vo.NotificationType

interface NotificationSettingRepository {
    fun save(setting: NotificationSetting): NotificationSetting
    fun saveAll(settings: List<NotificationSetting>): List<NotificationSetting>
    fun findAllByMemberId(memberPk: Long): List<NotificationSetting>
    fun findByMemberIdAndNotificationType(memberPk: Long, notificationType: NotificationType): NotificationSetting?
}
