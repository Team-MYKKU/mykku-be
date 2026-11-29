package com.example.mykku.auth.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.convert.DurationUnit
import java.time.Duration
import java.time.temporal.ChronoUnit

@ConfigurationProperties(prefix = "oauth.http-client")
data class OauthHttpClientProperties(
    @DurationUnit(ChronoUnit.SECONDS)
    val connectTimeout: Duration = DEFAULT_TIMEOUT,
    @DurationUnit(ChronoUnit.SECONDS)
    val readTimeout: Duration = DEFAULT_TIMEOUT
) {
    init {
        require(connectTimeout > PROXY_READ_TIMEOUT && readTimeout > PROXY_READ_TIMEOUT) {
            "OAuth HTTP 타임아웃은 nginx proxy_read_timeout(${PROXY_READ_TIMEOUT.seconds}초)보다 길어야 합니다"
        }
    }

    companion object {
        val DEFAULT_TIMEOUT: Duration = Duration.ofSeconds(65)
        val PROXY_READ_TIMEOUT: Duration = Duration.ofSeconds(60)
    }
}
