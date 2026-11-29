package com.example.mykku.auth.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties(prefix = "oauth.http-client")
data class OauthHttpClientProperties(
    val connectTimeout: Duration = DEFAULT_TIMEOUT,
    val readTimeout: Duration = DEFAULT_TIMEOUT
) {
    init {
        require(connectTimeout.isPositive && readTimeout.isPositive) { "OAuth HTTP 타임아웃은 0보다 커야 합니다" }
    }

    companion object {
        val DEFAULT_TIMEOUT: Duration = Duration.ofSeconds(65)
    }
}
