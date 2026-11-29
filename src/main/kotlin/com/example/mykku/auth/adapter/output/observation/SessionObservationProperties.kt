package com.example.mykku.auth.adapter.output.observation

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties(prefix = "auth.session-observation", ignoreInvalidFields = true)
class SessionObservationProperties {
    var enabled: Boolean = false
    var assumedMaxSessionAge: Duration = Duration.ofDays(30)
    var dailyRecordLimit: Long = 20_000
}
