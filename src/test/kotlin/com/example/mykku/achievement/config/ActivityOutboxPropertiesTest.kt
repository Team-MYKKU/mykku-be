package com.example.mykku.achievement.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration
import java.time.Duration

@DisplayName("칭호 활동 아웃박스 설정 - 단위 없는 숫자는 초, 음수·0 이하·잘못된 값은 기본값 (BUG-05)")
class ActivityOutboxPropertiesTest {

    private val contextRunner = ApplicationContextRunner().withUserConfiguration(PropertiesConfig::class.java)

    @Test
    fun `설정이 없으면 기본값(1분·10회·100행·10초)이다`() {
        contextRunner.run { context ->
            assertThat(effective(context.getBean(ActivityOutboxProperties::class.java)))
                .containsExactly(Duration.ofMinutes(1), 10, 100, Duration.ofSeconds(10))
        }
    }

    @Test
    fun `단위 없는 숫자는 초로 읽고 단위가 있으면 그 단위로 읽는다`() {
        contextRunner.withPropertyValues(
            "$PREFIX.retry-min-age=90", "$PREFIX.drain-timeout=1500ms", "$PREFIX.max-attempts=3",
            "$PREFIX.retry-batch-size=20"
        ).run { context ->
            assertThat(effective(context.getBean(ActivityOutboxProperties::class.java)))
                .containsExactly(Duration.ofSeconds(90), 3, 20, Duration.ofMillis(1500))
        }
    }

    @Test
    fun `음수 시간·0 이하 횟수와 개수·해석할 수 없는 값은 기본값으로 쓰고 0초는 그대로 쓴다`() {
        contextRunner.withPropertyValues(
            "$PREFIX.retry-min-age=-5s", "$PREFIX.drain-timeout=0s", "$PREFIX.max-attempts=0",
            "$PREFIX.retry-batch-size=abc"
        ).run { context ->
            assertThat(effective(context.getBean(ActivityOutboxProperties::class.java)))
                .containsExactly(Duration.ofMinutes(1), 10, 100, Duration.ZERO)
        }
    }

    private fun effective(properties: ActivityOutboxProperties): List<Any> = listOf(
        properties.effectiveRetryMinAge(),
        properties.effectiveMaxAttempts(),
        properties.effectiveRetryBatchSize(),
        properties.effectiveDrainTimeout()
    )

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(ActivityOutboxProperties::class)
    class PropertiesConfig

    private companion object {
        const val PREFIX = "achievement.activity-outbox"
    }
}
