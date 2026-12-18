package com.example.mykku.notification.application.usecase

import com.example.mykku.notification.application.dto.GetNotificationSettingsQuery
import com.example.mykku.notification.application.dto.NotificationSettingResult
import com.example.mykku.notification.application.dto.UpdateNotificationSettingCommand
import com.example.mykku.notification.application.port.input.ManageNotificationSettingUseCase
import com.example.mykku.notification.application.port.output.NotificationSettingRepository
import com.example.mykku.notification.domain.entity.NotificationSetting
import com.example.mykku.notification.domain.vo.NotificationType
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class ManageNotificationSettingUseCaseImpl(
    private val notificationSettingRepository: NotificationSettingRepository
) : ManageNotificationSettingUseCase {

    override fun getOrCreateSettings(query: GetNotificationSettingsQuery): List<NotificationSettingResult> {
        val settings = notificationSettingRepository.findAllByMemberId(query.memberId)

        val existingTypes = settings.map { it.notificationType }.toSet()
        val missingTypes = NotificationType.entries.filter { it !in existingTypes }
        if (missingTypes.isEmpty()) return settings.map { NotificationSettingResult.from(it) }

        val newSettings = missingTypes.map { NotificationSetting.create(query.memberId, it) }
        val savedNewSettings = notificationSettingRepository.saveAll(newSettings)
        return (settings + savedNewSettings).map { NotificationSettingResult.from(it) }
    }

    override fun updateSetting(command: UpdateNotificationSettingCommand): NotificationSettingResult {
        val existingSetting = notificationSettingRepository.findByMemberIdAndNotificationType(
            command.memberId,
            command.notificationType
        )

        val setting = if (existingSetting != null) {
            existingSetting.updateEnabled(command.isEnabled)
            notificationSettingRepository.save(existingSetting)
        } else {
            val newSetting = newNotificationSetting(command)
            notificationSettingRepository.save(newSetting)
        }

        return NotificationSettingResult.from(setting)
    }

    private fun newNotificationSetting(command: UpdateNotificationSettingCommand): NotificationSetting {
        return NotificationSetting.create(
            memberId = command.memberId,
            notificationType = command.notificationType,
            isEnabled = command.isEnabled
        )
    }
}
