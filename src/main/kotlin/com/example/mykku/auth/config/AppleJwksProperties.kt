package com.example.mykku.auth.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.convert.DurationUnit
import java.time.Duration
import java.time.temporal.ChronoUnit

@ConfigurationProperties(prefix = "oauth.apple-jwks", ignoreInvalidFields = true)
class AppleJwksProperties {

    @field:DurationUnit(ChronoUnit.DAYS)
    var retiredKeyWarnAfter: Duration = DEFAULT_RETIRED_KEY_WARN_AFTER

    fun effectiveRetiredKeyWarnAfter(): Duration {
        if (retiredKeyWarnAfter.isNegative || retiredKeyWarnAfter.isZero) return DEFAULT_RETIRED_KEY_WARN_AFTER
        return retiredKeyWarnAfter
    }

    companion object {
        val DEFAULT_RETIRED_KEY_WARN_AFTER: Duration = Duration.ofDays(7)
    }
}
