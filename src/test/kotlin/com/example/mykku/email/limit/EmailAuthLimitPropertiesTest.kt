package com.example.mykku.email.limit

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.source.ConfigurationPropertySources
import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.PropertySource
import org.springframework.core.env.StandardEnvironment
import org.springframework.core.env.SystemEnvironmentPropertySource
import java.time.Duration

@DisplayName("이메일 인증 한도 설정 - 기본값은 관측 모드와 D6 값, 배포 설정으로만 바꾼다")
class EmailAuthLimitPropertiesTest {

    @Test
    fun `설정이 없으면 강제가 꺼져 있고 D6 한도 값과 1초 예산이다`() {
        val properties = bind(MapPropertySource("empty", emptyMap()))

        assertThat(properties.enforce).isFalse()
        assertThat(properties.redisBudget).isEqualTo(Duration.ofSeconds(1))
        assertThat(limits(properties)).containsExactly(5, 20, 10, 20, 3, 5)
    }

    @ParameterizedTest(name = "{0}=true")
    @ValueSource(strings = ["EMAIL_AUTH_LIMIT_ENFORCE", "EMAILAUTH_LIMIT_ENFORCE"])
    fun `배포 환경 변수로 강제를 켤 수 있다`(variable: String) {
        val environment = SystemEnvironmentPropertySource(
            StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
            mapOf<String, Any>(variable to "true")
        )

        assertThat(bind(environment).enforce).isTrue()
    }

    @Test
    fun `한도 값과 예산은 email-auth limit 아래 키로 바꾼다`() {
        val properties = bind(
            MapPropertySource(
                "overrides",
                mapOf("email-auth.limit.sends-per-hour" to "3", "email-auth.limit.redis-budget" to "500ms")
            )
        )

        assertThat(properties.sendsPerHour).isEqualTo(3)
        assertThat(properties.redisBudget).isEqualTo(Duration.ofMillis(500))
        assertThat(properties.enforce).isFalse()
    }

    private fun bind(source: PropertySource<*>): EmailAuthLimitProperties =
        Binder(ConfigurationPropertySources.from(source).filterNotNull())
            .bind(PREFIX, EmailAuthLimitProperties::class.java)
            .orElseGet { EmailAuthLimitProperties() }

    private fun limits(properties: EmailAuthLimitProperties): List<Int> = listOf(
        properties.codeAttempts,
        properties.codeFailuresPerDay,
        properties.sendsPerHour,
        properties.sendsPerDay,
        properties.temporaryPasswordsPerTenMinutes,
        properties.temporaryPasswordsPerDay
    )

    private companion object {
        const val PREFIX = "email-auth.limit"
    }
}
