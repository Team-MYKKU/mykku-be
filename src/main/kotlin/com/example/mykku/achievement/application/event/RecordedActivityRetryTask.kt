package com.example.mykku.achievement.application.event

import com.example.mykku.achievement.application.dto.RecordedActivity

class RecordedActivityRetryTask(
    val activities: List<RecordedActivity>,
    private val retry: () -> Unit
) : Runnable {

    override fun run() {
        retry()
    }
}
