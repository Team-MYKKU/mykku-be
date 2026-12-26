package com.example.mykku.achievement.application.dto

import java.time.LocalDateTime

data class RetryRecordedActivitiesCommand(
    val createdBefore: LocalDateTime
)
