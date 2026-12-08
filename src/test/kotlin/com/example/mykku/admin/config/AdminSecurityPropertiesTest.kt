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

    @Configuration
    @EnableConfigurationProperties(AdminSecurityProperties::class)
    class PropertiesConfiguration
}
