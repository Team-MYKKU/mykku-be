package com.example.mykku.achievement.application.port.input

import com.example.mykku.achievement.application.dto.RecordedActivity
import com.example.mykku.achievement.domain.vo.ActivityType

interface AwardTitlesUseCase {
    fun handleActivity(memberPk: Long, activityType: ActivityType)
    fun handleRecordedActivity(activity: RecordedActivity): Boolean
}
