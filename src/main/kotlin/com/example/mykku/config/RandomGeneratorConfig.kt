package com.example.mykku.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.security.SecureRandom
import java.util.random.RandomGenerator

@Configuration
class RandomGeneratorConfig {

    @Bean
    fun randomGenerator(): RandomGenerator = SecureRandom()
}
