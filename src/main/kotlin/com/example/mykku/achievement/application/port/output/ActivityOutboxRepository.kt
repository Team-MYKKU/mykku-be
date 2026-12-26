package com.example.mykku.achievement.application.port.output

import com.example.mykku.achievement.application.dto.RecordedActivity
import com.example.mykku.achievement.application.event.ActivityEvent
import java.time.LocalDateTime

interface ActivityOutboxRepository {
    fun appendInCurrentTransaction(event: ActivityEvent): Long?
    fun deleteRetryable(id: Long, maxAttempts: Int): Boolean
    fun findPendingBefore(
        activity: RecordedActivity,
        afterId: Long,
        maxAttempts: Int,
        limit: Int
    ): List<RecordedActivity>
    fun findRetryable(
        createdBefore: LocalDateTime,
        maxAttempts: Int,
        afterId: Long,
        excludedMemberPks: Set<Long>,
        limit: Int
    ): List<RecordedActivity>
    fun increaseAttempts(id: Long, maxAttempts: Int): Int?
}
