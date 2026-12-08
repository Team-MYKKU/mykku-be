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
    }

    class CrossOriginGuard {
        var enabled: Boolean = false
    }
}
