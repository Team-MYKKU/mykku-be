package com.example.mykku.auth.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.convert.DurationUnit
import java.time.Duration
import java.time.temporal.ChronoUnit

@ConfigurationProperties(prefix = "oauth.audience", ignoreInvalidFields = true)
class OauthAudienceProperties {
    var google = Google()
    var kakao = Kakao()
    var apple = Apple()

    @field:DurationUnit(ChronoUnit.SECONDS)
    var checkConnectTimeout: Duration = DEFAULT_CHECK_CONNECT_TIMEOUT

    @field:DurationUnit(ChronoUnit.SECONDS)
    var checkReadTimeout: Duration = DEFAULT_CHECK_READ_TIMEOUT

    @field:DurationUnit(ChronoUnit.SECONDS)
    var enforceBudget: Duration = Duration.ofSeconds(50)

    var observerThreads: Int = 2
    var observerQueueCapacity: Int = 100

    class Google {
        var allowedClientIds: List<String> = emptyList()
        var enforce: Boolean = false
    }

    class Kakao {
        var allowedAppIds: List<String> = emptyList()
        var enforce: Boolean = false
    }

    class Apple {
        var allowedAudiences: List<String> = emptyList()
        var enforce: Boolean = false
    }

    fun effectiveConnectTimeout(): Duration = positiveOr(checkConnectTimeout, DEFAULT_CHECK_CONNECT_TIMEOUT)

    fun effectiveReadTimeout(): Duration = positiveOr(checkReadTimeout, DEFAULT_CHECK_READ_TIMEOUT)

    fun effectiveObserverThreads(): Int = observerThreads.coerceAtLeast(1)

    fun effectiveObserverQueueCapacity(): Int = observerQueueCapacity.coerceAtLeast(1)

    private fun positiveOr(value: Duration, fallback: Duration): Duration =
        if (value.isNegative || value.isZero) fallback else value

    companion object {
        val DEFAULT_CHECK_CONNECT_TIMEOUT: Duration = Duration.ofSeconds(3)
        val DEFAULT_CHECK_READ_TIMEOUT: Duration = Duration.ofSeconds(5)
    }
}
