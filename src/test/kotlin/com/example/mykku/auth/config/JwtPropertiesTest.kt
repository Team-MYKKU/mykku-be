package com.example.mykku.auth.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource

@DisplayName("JwtProperties 만료 시간 - Long 밀리초, 기본값 86400000·1209600000, 설정 키 그대로 (READ-19)")
class JwtPropertiesTest {

    @Test
    fun `생성자 기본값은 액세스 86400000ms(1일), 리프레시 1209600000ms(14일)이다`() {
        val properties = JwtProperties(secret = SECRET)

        assertThat(properties.accessTokenExpiration).isEqualTo(86_400_000L)
        assertThat(properties.refreshTokenExpiration).isEqualTo(1_209_600_000L)
    }

    @Test
    fun `만료 키가 없는 설정을 바인딩하면 기본값이다`() {
        val properties = bind(mapOf("jwt.secret" to SECRET))

        assertThat(properties.accessTokenExpiration).isEqualTo(86_400_000L)
        assertThat(properties.refreshTokenExpiration).isEqualTo(1_209_600_000L)
    }

    @Test
    fun `jwt access-token-expiration·refresh-token-expiration 키로 밀리초 숫자를 받는다`() {
        val properties = bind(
            mapOf(
                "jwt.secret" to SECRET,
                "jwt.access-token-expiration" to "3600000",
                "jwt.refresh-token-expiration" to "7200000"
            )
        )

        assertThat(properties.accessTokenExpiration).isEqualTo(3_600_000L)
        assertThat(properties.refreshTokenExpiration).isEqualTo(7_200_000L)
    }

    private fun bind(values: Map<String, String>): JwtProperties =
        Binder(MapConfigurationPropertySource(values)).bind("jwt", JwtProperties::class.java).get()

    private companion object {
        const val SECRET = "unit-test-secret-key-that-is-long-enough-for-hmac-sha256-signing"
    }
}
