package com.example.mykku.achievement.adapter.input.scheduler

import com.example.mykku.achievement.application.dto.RetryRecordedActivitiesCommand
import com.example.mykku.achievement.application.port.input.RetryRecordedActivitiesUseCase
import com.example.mykku.achievement.config.ActivityOutboxProperties
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.LocalDateTime

@Component
@ConditionalOnProperty(
    prefix = "achievement.activity-outbox",
    name = ["retry-enabled"],
    havingValue = "true",
    matchIfMissing = true
)
class ActivityOutboxRetryScheduler(
    private val retryRecordedActivitiesUseCase: RetryRecordedActivitiesUseCase,
    private val properties: ActivityOutboxProperties,
    private val clock: Clock
) {

    @Scheduled(fixedDelayString = RETRY_INTERVAL, initialDelayString = RETRY_INTERVAL)
    fun retry() {
        val createdBefore = LocalDateTime.now(clock).minus(properties.effectiveRetryMinAge())
        retryRecordedActivitiesUseCase.execute(RetryRecordedActivitiesCommand(createdBefore))
    }

    private companion object {
        const val RETRY_INTERVAL = "\${achievement.activity-outbox.retry-interval:1m}"
    }
}
