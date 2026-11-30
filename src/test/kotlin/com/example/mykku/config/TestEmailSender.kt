package com.example.mykku.config

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary

@TestConfiguration
class TestEmailSenderConfig {

    @Bean
    @Primary
    fun emailSender(): RecordingEmailSender {
        return RecordingEmailSender()
    }
}
