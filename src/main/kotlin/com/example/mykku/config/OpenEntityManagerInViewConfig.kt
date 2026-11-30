package com.example.mykku.config

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnBooleanProperty(name = ["spring.jpa.open-in-view"], matchIfMissing = true)
class OpenEntityManagerInViewConfig {

    @Bean
    fun openEntityManagerInViewInterceptor(): OpenEntityManagerInViewInterceptor =
        OpenEntityManagerInViewInterceptor()

    @Bean
    fun openEntityManagerInViewInterceptorConfigurer(
        openEntityManagerInViewInterceptor: OpenEntityManagerInViewInterceptor
    ): WebMvcConfigurer = object : WebMvcConfigurer {
        override fun addInterceptors(registry: InterceptorRegistry) {
            registry.addWebRequestInterceptor(openEntityManagerInViewInterceptor)
                .excludePathPatterns(EMAIL_AUTH_PATHS)
        }
    }

    private companion object {
        const val EMAIL_AUTH_PATHS = "/api/v1/email-auth/**"
    }
}
