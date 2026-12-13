package com.example.mykku.auth.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Instant

@ConfigurationProperties(prefix = "jwt")
data class JwtProperties(
    val secret: String,
    val accessTokenExpiration: Long = 86400000, // 1 day in milliseconds
    val refreshTokenExpiration: Long = 1209600000, // 14 days in milliseconds
    // 키 교체 유예(D10 J2). secret을 새 키로 바꾼 뒤에도 유예 기간에는 이전 키로 서명한 토큰을 받는다.
    // 비어 있으면 지금처럼 secret 하나로만 검증한다
    val previousSecrets: List<String> = emptyList(),
    // 새 secret으로 서명을 시작한 시각. previousSecrets가 있으면 반드시 넣는다
    val rotatedAt: Instant? = null
)
