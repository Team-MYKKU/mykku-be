package com.example.mykku.auth.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Instant

@ConfigurationProperties(prefix = "jwt")
data class JwtProperties(
    val secret: String,
    val accessTokenExpiration: Long = DEFAULT_ACCESS_TOKEN_EXPIRATION_MS,
    val refreshTokenExpiration: Long = DEFAULT_REFRESH_TOKEN_EXPIRATION_MS,
    // 키 교체 유예(D10 J2). secret을 새 키로 바꾼 뒤에도 키마다 유예 기간에는 그 키로 서명한 토큰을 받는다.
    // 비어 있으면 지금처럼 secret 하나로만 검증한다
    val previousKeys: List<PreviousKey> = emptyList()
) {
    data class PreviousKey(
        val secret: String,
        // 이 키 대신 새 키로 서명을 시작한 시각. 유예 끝 = retiredAt + 액세스·리프레시 만료 중 큰 값 + 1일
        val retiredAt: Instant
    )

    companion object {
        private const val DEFAULT_ACCESS_TOKEN_EXPIRATION_MS = 86400000L
        private const val DEFAULT_REFRESH_TOKEN_EXPIRATION_MS = 1209600000L
    }
}
