package com.example.mykku.email.limit

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties(prefix = "email-auth.limit", ignoreInvalidFields = true)
class EmailAuthLimitProperties {
    var enforce: Boolean = false
    var redisBudget: Duration = Duration.ofSeconds(1)
    var codeAttempts: Int = 5
    var codeFailuresPerDay: Int = 20
    var sendsPerHour: Int = 10
    var sendsPerDay: Int = 20
    var temporaryPasswordsPerTenMinutes: Int = 3
    var temporaryPasswordsPerDay: Int = 5
}
