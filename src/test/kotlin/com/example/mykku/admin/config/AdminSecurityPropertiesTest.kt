package com.example.mykku.admin.config

import ch.qos.logback.classic.Level
import com.example.mykku.auth.support.MutableClock
import com.example.mykku.common.redis.LimitRedisClient
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration
import java.time.Duration
import java.time.Instant

@DisplayName("어드민 보호 설정 - 기본은 모두 꺼짐(지금 동작), 형식이 틀린 값은 기본값으로 두고 기동 때 실제 값을 남긴다 (SEC-08·SEC-25(1))")
class AdminSecurityPropertiesTest {

    private val runner = ApplicationContextRunner().withUserConfiguration(PropertiesConfiguration::class.java)

    @Test
    fun `설정이 없으면 지연과 교차 출처 거부가 꺼져 있고 예시 기본값이다`() {
        runner.run { context ->
            val properties = context.getBean(AdminSecurityProperties::class.java)
            assertThat(properties.loginThrottle.enabled).isFalse()
            assertThat(properties.crossOriginGuard.enabled).isFalse()
            assertThat(properties.allowedOrigin).isEmpty()
            assertThat(properties.loginThrottle.failureLimit).isEqualTo(5)
            assertThat(properties.loginThrottle.failureWindow).isEqualTo(Duration.ofMinutes(15))
            assertThat(properties.loginThrottle.interval).isEqualTo(Duration.ofSeconds(10))
            assertThat(properties.loginThrottle.maxWaitingPerIp).isEqualTo(3)
            assertThat(properties.loginThrottle.maxWaitingTotal).isEqualTo(10)
        }
    }

    @Test
    fun `형식이 틀린 값은 무시되어 앱이 뜨고 기본값이 그대로다`() {
        runner.withPropertyValues(
            "admin.login-throttle.enabled=yes please", "admin.login-throttle.interval=soon",
            "admin.cross-origin-guard.enabled=ture"
        ).run { context ->
            assertThat(context).hasNotFailed()
            val properties = context.getBean(AdminSecurityProperties::class.java)
            assertThat(properties.loginThrottle.enabled).isFalse()
            assertThat(properties.loginThrottle.interval).isEqualTo(Duration.ofSeconds(10))
            assertThat(properties.crossOriginGuard.enabled).isFalse()
        }
    }

    @Test
    fun `기동 때 묶인 값을 INFO 한 줄로 남기고 허용 출처는 설정 여부만 남긴다`() {
        val properties = AdminSecurityProperties().apply { allowedOrigin = "https://admin.mykku.kr" }

        val logs = LogCapture(AdminLoginThrottle::class.java).use { capture ->
            AdminLoginThrottle(mock(LimitRedisClient::class.java), properties, MutableClock(Instant.EPOCH))
            capture.messages(Level.INFO)
        }

        assertThat(logs).containsExactly(
            "어드민 보호 설정: loginThrottle.enabled=false, failureLimit=5, failureWindow=PT15M, interval=PT10S, " +
                "maxWaitingPerIp=3, maxWaitingTotal=10, crossOriginGuard.enabled=false, allowedOriginSet=true"
        )
    }

    @Test
    fun `형식은 맞지만 0 이하인 값은 그 항목만 기본값으로 쓰고 기동 때 키 이름만 WARN으로 남긴다`() {
        val properties = AdminSecurityProperties()
        properties.loginThrottle.apply {
            enabled = true
            failureLimit = 0
            failureWindow = Duration.ZERO
            interval = Duration.ofMillis(-5)
            maxWaitingPerIp = 0
            maxWaitingTotal = -1
            redisBudget = Duration.ZERO
        }

        val warnings = LogCapture(AdminLoginThrottle::class.java).use { capture ->
            AdminLoginThrottle(mock(LimitRedisClient::class.java), properties, MutableClock(Instant.EPOCH))
            capture.messages(Level.WARN)
        }

        val effective = properties.loginThrottle.effective()
        val defaults = AdminSecurityProperties.LoginThrottle()
        assertThat(effective.enabled).isTrue()
        assertThat(listOf(effective.failureLimit, effective.maxWaitingPerIp, effective.maxWaitingTotal))
            .containsExactly(defaults.failureLimit, defaults.maxWaitingPerIp, defaults.maxWaitingTotal)
        assertThat(listOf(effective.failureWindow, effective.interval, effective.redisBudget))
            .containsExactly(defaults.failureWindow, defaults.interval, defaults.redisBudget)
        assertThat(warnings).hasSize(6).allMatch { it.startsWith("어드민 로그인 지연 설정 값이 범위 밖이라 기본값을 씁니다: key=") }
    }

    @Test
    fun `범위 안의 값은 그대로 쓴다`() {
        val settings = AdminSecurityProperties.LoginThrottle().apply {
            failureLimit = 1
            interval = Duration.ofMillis(1)
            maxWaitingPerIp = 1
        }

        val effective = settings.effective()

        assertThat(listOf(effective.failureLimit, effective.maxWaitingPerIp)).containsExactly(1, 1)
        assertThat(effective.interval).isEqualTo(Duration.ofMillis(1))
        assertThat(settings.outOfRangeKeys()).isEmpty()
    }

    @Configuration
    @EnableConfigurationProperties(AdminSecurityProperties::class)
    class PropertiesConfiguration
}
