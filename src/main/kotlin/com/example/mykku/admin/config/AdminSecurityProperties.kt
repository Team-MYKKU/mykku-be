package com.example.mykku.admin.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties(prefix = "admin", ignoreInvalidFields = true)
class AdminSecurityProperties {
    var loginThrottle = LoginThrottle()
    var crossOriginGuard = CrossOriginGuard()
    var allowedOrigin: String = ""

    class LoginThrottle {
        var enabled: Boolean = false
        var failureLimit: Int = 5
        var failureWindow: Duration = Duration.ofMinutes(15)
        var interval: Duration = Duration.ofSeconds(10)
        var maxWaitingPerIp: Int = 3
        var maxWaitingTotal: Int = 10
        var redisBudget: Duration = Duration.ofSeconds(1)

        /** 형식은 맞지만 지연을 무력화하거나 맞는 토큰까지 막는 값(0 이하)은 그 항목만 기본값으로 바꾼 사본. */
        fun effective(): LoginThrottle {
            val defaults = LoginThrottle()
            return LoginThrottle().also {
                it.enabled = enabled
                it.failureLimit = if (failureLimit >= 1) failureLimit else defaults.failureLimit
                it.failureWindow = if (failureWindow.toMillis() >= 1) failureWindow else defaults.failureWindow
                it.interval = if (interval.toMillis() >= 1) interval else defaults.interval
                it.maxWaitingPerIp = if (maxWaitingPerIp >= 1) maxWaitingPerIp else defaults.maxWaitingPerIp
                it.maxWaitingTotal = if (maxWaitingTotal >= 1) maxWaitingTotal else defaults.maxWaitingTotal
                it.redisBudget = if (redisBudget.toMillis() >= 1) redisBudget else defaults.redisBudget
            }
        }

        fun outOfRangeKeys(): List<String> = listOfNotNull(
            "failure-limit".takeIf { failureLimit < 1 },
            "failure-window".takeIf { failureWindow.toMillis() < 1 },
            "interval".takeIf { interval.toMillis() < 1 },
            "max-waiting-per-ip".takeIf { maxWaitingPerIp < 1 },
            "max-waiting-total".takeIf { maxWaitingTotal < 1 },
            "redis-budget".takeIf { redisBudget.toMillis() < 1 }
        )
    }

    class CrossOriginGuard {
        var enabled: Boolean = false
    }
}
