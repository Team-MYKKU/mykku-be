package com.example.mykku.achievement.application.dto

import com.example.mykku.achievement.domain.vo.ActivityType

data class RecordedActivity(
    val id: Long,
    val memberPk: Long,
    val activityType: ActivityType
)
