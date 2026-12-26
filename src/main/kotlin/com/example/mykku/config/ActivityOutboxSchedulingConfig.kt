package com.example.mykku.config

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(
    prefix = "achievement.activity-outbox",
    name = ["retry-enabled"],
    havingValue = "true",
    matchIfMissing = true
)
class ActivityOutboxSchedulingConfig
