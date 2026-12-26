package com.example.mykku.achievement.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.convert.DurationUnit
import java.time.Duration
import java.time.temporal.ChronoUnit

@ConfigurationProperties(prefix = "achievement.activity-outbox", ignoreInvalidFields = true)
class ActivityOutboxProperties {

    @field:DurationUnit(ChronoUnit.SECONDS)
    var retryMinAge: Duration = DEFAULT_RETRY_MIN_AGE

    var maxAttempts: Int = DEFAULT_MAX_ATTEMPTS

    var retryBatchSize: Int = DEFAULT_RETRY_BATCH_SIZE

    @field:DurationUnit(ChronoUnit.SECONDS)
    var drainTimeout: Duration = DEFAULT_DRAIN_TIMEOUT

    fun effectiveRetryMinAge(): Duration = if (retryMinAge.isNegative) DEFAULT_RETRY_MIN_AGE else retryMinAge

    fun effectiveMaxAttempts(): Int = if (maxAttempts > 0) maxAttempts else DEFAULT_MAX_ATTEMPTS

    fun effectiveRetryBatchSize(): Int = if (retryBatchSize > 0) retryBatchSize else DEFAULT_RETRY_BATCH_SIZE

    fun effectiveDrainTimeout(): Duration = if (drainTimeout.isNegative) DEFAULT_DRAIN_TIMEOUT else drainTimeout

    companion object {
        val DEFAULT_RETRY_MIN_AGE: Duration = Duration.ofMinutes(1)
        const val DEFAULT_MAX_ATTEMPTS = 10
        const val DEFAULT_RETRY_BATCH_SIZE = 100
        val DEFAULT_DRAIN_TIMEOUT: Duration = Duration.ofSeconds(10)
    }
}
