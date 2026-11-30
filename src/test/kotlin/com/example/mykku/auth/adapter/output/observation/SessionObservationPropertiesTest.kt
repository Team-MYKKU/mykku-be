package com.example.mykku.auth.adapter.output.observation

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

@DisplayName("세션 관측 설정 - 기본값은 꺼짐·가정 최대 수명 30일·24시간 기록 상한 20,000 (SEC-09 ③, D12)")
class SessionObservationPropertiesTest {

    @Test
    fun `설정이 없으면 관측이 꺼져 있고 가정 최대 수명 30일과 기록 상한 20000이다`() {
        val properties = bind(MapPropertySource("empty", emptyMap()))

        assertThat(properties.enabled).isFalse()
        assertThat(properties.assumedMaxSessionAge).isEqualTo(Duration.ofDays(30))
        assertThat(properties.dailyRecordLimit).isEqualTo(20_000L)
    }

    @Test
    fun `배포 환경 변수로 관측을 켤 수 있다`() {
        val environment = SystemEnvironmentPropertySource(
            StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
            mapOf<String, Any>("AUTH_SESSION_OBSERVATION_ENABLED" to "true")
        )

        assertThat(bind(environment).enabled).isTrue()
    }

    @Test
    fun `가정 최대 수명과 기록 상한은 auth session-observation 아래 키로 바꾼다`() {
        val overrides = mapOf(
            "auth.session-observation.assumed-max-session-age" to "7d",
            "auth.session-observation.daily-record-limit" to "500"
        )

        val properties = bind(MapPropertySource("overrides", overrides))

        assertThat(properties.assumedMaxSessionAge).isEqualTo(Duration.ofDays(7))
        assertThat(properties.dailyRecordLimit).isEqualTo(500L)
        assertThat(properties.enabled).isFalse()
    }

    private fun bind(source: PropertySource<*>): SessionObservationProperties =
        Binder(ConfigurationPropertySources.from(source).filterNotNull())
            .bind("auth.session-observation", SessionObservationProperties::class.java)
            .orElseGet { SessionObservationProperties() }
}
