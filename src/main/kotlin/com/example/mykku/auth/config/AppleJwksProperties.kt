package com.example.mykku.auth.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.convert.DurationUnit
import java.time.Duration
import java.time.temporal.ChronoUnit

@ConfigurationProperties(prefix = "oauth.apple-jwks", ignoreInvalidFields = true)
class AppleJwksProperties {

    @field:DurationUnit(ChronoUnit.SECONDS)
    var unknownKidRefetchInterval: Duration = DEFAULT_UNKNOWN_KID_REFETCH_INTERVAL

    @field:DurationUnit(ChronoUnit.DAYS)
    var retiredKeyRejectAfter: Duration = DEFAULT_RETIRED_KEY_REJECT_AFTER

    fun effectiveUnknownKidRefetchInterval(): Duration =
        positiveOrDefault(unknownKidRefetchInterval, DEFAULT_UNKNOWN_KID_REFETCH_INTERVAL)

    fun effectiveRetiredKeyRejectAfter(): Duration =
        positiveOrDefault(retiredKeyRejectAfter, DEFAULT_RETIRED_KEY_REJECT_AFTER)

    private fun positiveOrDefault(value: Duration, default: Duration): Duration {
        if (value.isNegative || value.isZero) return default
        return value
    }

    companion object {
        val DEFAULT_UNKNOWN_KID_REFETCH_INTERVAL: Duration = Duration.ofSeconds(30)
        val DEFAULT_RETIRED_KEY_REJECT_AFTER: Duration = Duration.ofDays(7)
    }
}
