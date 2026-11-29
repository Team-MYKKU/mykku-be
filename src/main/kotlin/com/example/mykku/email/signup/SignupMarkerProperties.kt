package com.example.mykku.email.signup

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties(prefix = "email-auth.signup-marker", ignoreInvalidFields = true)
class SignupMarkerProperties {
    var enabled: Boolean = true
    var ttl: Duration = Duration.ofHours(24)
}
