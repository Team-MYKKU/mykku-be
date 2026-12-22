package com.example.mykku.config

import ch.qos.logback.classic.Level
import com.example.mykku.auth.adapter.output.observation.SessionObservationProperties
import com.example.mykku.auth.config.AppleJwksProperties
import com.example.mykku.auth.config.OauthAudienceProperties
import com.example.mykku.email.limit.EmailAuthLimitProperties
import com.example.mykku.email.signup.SignupMarkerProperties
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import java.time.Duration

@DisplayName("새 보안 플래그 설정 - 형식이 틀린 값은 기동을 막지 않고 기본값(지금 동작)으로 두며 기동 때 실제 값을 남긴다")
class SecurityFlagPropertiesBindingTest {

    private val runner = ApplicationContextRunner().withUserConfiguration(FlagConfiguration::class.java)

    @Test
    fun `형식이 틀린 플래그 값은 무시되어 앱이 뜨고 기본값이 그대로다`() {
        runner.withPropertyValues(*INVALID_VALUES).run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context.getBean(EmailAuthLimitProperties::class.java).enforce).isFalse()
            assertThat(context.getBean(EmailAuthLimitProperties::class.java).codeAttempts).isEqualTo(5)
            assertThat(context.getBean(SignupMarkerProperties::class.java).ttl).isEqualTo(Duration.ofHours(24))
            assertThat(context.getBean(SessionObservationProperties::class.java).enabled).isFalse()
            assertThat(context.getBean(OauthAudienceProperties::class.java).google.enforce).isFalse()
            assertThat(context.getBean(AppleJwksProperties::class.java).retiredKeyRejectAfter)
                .isEqualTo(Duration.ofDays(7))
            assertThat(context.getBean(AppleJwksProperties::class.java).unknownKidRefetchInterval)
                .isEqualTo(Duration.ofSeconds(30))
        }
    }

    @Test
    fun `형식이 맞는 값은 그대로 묶인다`() {
        runner.withPropertyValues(*VALID_VALUES).run { context ->
            assertThat(context.getBean(EmailAuthLimitProperties::class.java).enforce).isTrue()
            assertThat(context.getBean(SignupMarkerProperties::class.java).enabled).isFalse()
            assertThat(context.getBean(SessionObservationProperties::class.java).enabled).isTrue()
            assertThat(context.getBean(OauthAudienceProperties::class.java).kakao.enforce).isTrue()
        }
    }

    @Test
    fun `기동 때 세 기능의 실제로 묶인 값을 INFO로 남기고 형식이 틀린 값은 기본값으로 남긴다`() {
        LogCapture(SecurityFlagsStartupLog::class.java).use { capture ->
            runner.withPropertyValues(*STARTUP_LOG_VALUES).run { context ->
                assertThat(context).hasNotFailed()
            }

            assertThat(capture.messages(Level.INFO)).containsExactly(
                "이메일 인증 한도 설정: enforce=true, codeAttempts=7, codeFailuresPerDay=20, sendsPerHour=10, " +
                    "sendsPerDay=20, temporaryPasswordsPerTenMinutes=3, temporaryPasswordsPerDay=5, redisBudget=PT1S",
                "가입 검증 표식 설정: enabled=false, ttl=PT24H",
                "세션 관측 설정: enabled=true, dailyRecordLimit=123"
            )
        }
    }

    @Configuration
    @EnableConfigurationProperties(
        EmailAuthLimitProperties::class, SignupMarkerProperties::class, SessionObservationProperties::class,
        OauthAudienceProperties::class, AppleJwksProperties::class
    )
    @Import(SecurityFlagsStartupLog::class)
    class FlagConfiguration

    private companion object {
        val INVALID_VALUES = arrayOf(
            "email-auth.limit.enforce=ture", "email-auth.limit.code-attempts=five",
            "email-auth.signup-marker.ttl=a day", "auth.session-observation.enabled=yes please",
            "oauth.audience.google.enforce=on!", "oauth.apple-jwks.retired-key-reject-after=week",
            "oauth.apple-jwks.unknown-kid-refetch-interval=soon"
        )
        val STARTUP_LOG_VALUES = arrayOf(
            "email-auth.limit.enforce=true", "email-auth.limit.code-attempts=7", "email-auth.limit.sends-per-day=lots",
            "email-auth.signup-marker.enabled=false", "auth.session-observation.enabled=true",
            "auth.session-observation.daily-record-limit=123"
        )
        val VALID_VALUES = arrayOf(
            "email-auth.limit.enforce=true", "email-auth.signup-marker.enabled=false",
            "auth.session-observation.enabled=true", "oauth.audience.kakao.enforce=true"
        )
    }
}
