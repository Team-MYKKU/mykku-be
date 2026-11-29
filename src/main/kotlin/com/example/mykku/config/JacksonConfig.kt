package com.example.mykku.config

import org.springframework.beans.factory.config.BeanPostProcessor
import org.springframework.boot.jackson.autoconfigure.JsonFactoryBuilderCustomizer
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class JacksonConfig {

    @Bean
    fun jackson2CompatibleJsonFactoryCustomizer(): JsonFactoryBuilderCustomizer =
        JsonFactoryBuilderCustomizer { Jackson2CompatibleDefaults.applyTo(it) }

    @Bean
    fun jackson2CompatibleJsonMapperCustomizer(): JsonMapperBuilderCustomizer =
        JsonMapperBuilderCustomizer { Jackson2CompatibleDefaults.applyTo(it) }

    companion object {
        @Bean
        @JvmStatic
        fun jackson2CompatibleEndpointJsonMapperPostProcessor(): BeanPostProcessor =
            Jackson2CompatibleEndpointJsonMapperPostProcessor()
    }
}
