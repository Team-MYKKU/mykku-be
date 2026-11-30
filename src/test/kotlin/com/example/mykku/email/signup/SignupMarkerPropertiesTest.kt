package com.example.mykku.email.signup

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.source.ConfigurationPropertySources
import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.PropertySource
import org.springframework.core.env.StandardEnvironment
import org.springframework.core.env.SystemEnvironmentPropertySource
import java.time.Duration

@DisplayName("가입 검증 표식 설정 - 기본값은 켜짐·24시간, 배포 설정으로만 바꾼다 (SEC-06)")
class SignupMarkerPropertiesTest {

    @Test
    fun `설정이 없으면 표식이 켜져 있고 TTL은 24시간이다`() {
        val properties = bind(MapPropertySource("empty", emptyMap()))

        assertThat(properties.enabled).isTrue()
        assertThat(properties.ttl).isEqualTo(Duration.ofHours(24))
    }

    @Test
    fun `배포 환경 변수로 표식을 끌 수 있다`() {
        val environment = SystemEnvironmentPropertySource(
            StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
            mapOf<String, Any>("EMAIL_AUTH_SIGNUP_MARKER_ENABLED" to "false")
        )

        assertThat(bind(environment).enabled).isFalse()
    }

    @Test
    fun `TTL은 email-auth signup-marker ttl 키로 바꾼다`() {
        val properties = bind(MapPropertySource("overrides", mapOf("email-auth.signup-marker.ttl" to "48h")))

        assertThat(properties.ttl).isEqualTo(Duration.ofHours(48))
        assertThat(properties.enabled).isTrue()
    }

    private fun bind(source: PropertySource<*>): SignupMarkerProperties =
        Binder(ConfigurationPropertySources.from(source).filterNotNull())
            .bind("email-auth.signup-marker", SignupMarkerProperties::class.java)
            .orElseGet { SignupMarkerProperties() }
}
