package com.example.mykku.achievement.application.port.input

import com.example.mykku.achievement.application.dto.RetryRecordedActivitiesCommand

interface RetryRecordedActivitiesUseCase {
    fun execute(command: RetryRecordedActivitiesCommand)
}
