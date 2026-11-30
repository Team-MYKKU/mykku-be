package com.example.mykku.config

import com.example.mykku.auth.adapter.output.observation.SessionObservationProperties
import com.example.mykku.email.limit.EmailAuthLimitProperties
import com.example.mykku.email.signup.SignupMarkerProperties
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

@Component
class SecurityFlagsStartupLog(
    emailAuthLimit: EmailAuthLimitProperties,
    signupMarker: SignupMarkerProperties,
    sessionObservation: SessionObservationProperties
) {

    private val log = LoggerFactory.getLogger(SecurityFlagsStartupLog::class.java)

    init {
        logEmailAuthLimit(emailAuthLimit)
        log.info(SIGNUP_MARKER, signupMarker.enabled, signupMarker.ttl)
        log.info(SESSION_OBSERVATION, sessionObservation.enabled, sessionObservation.dailyRecordLimit)
    }

    private fun logEmailAuthLimit(limit: EmailAuthLimitProperties) {
        log.info(
            EMAIL_AUTH_LIMIT, limit.enforce, limit.codeAttempts, limit.codeFailuresPerDay, limit.sendsPerHour,
            limit.sendsPerDay, limit.temporaryPasswordsPerTenMinutes, limit.temporaryPasswordsPerDay, limit.redisBudget
        )
    }

    companion object {
        const val EMAIL_AUTH_LIMIT = "이메일 인증 한도 설정: enforce={}, codeAttempts={}, codeFailuresPerDay={}, " +
            "sendsPerHour={}, sendsPerDay={}, temporaryPasswordsPerTenMinutes={}, temporaryPasswordsPerDay={}, " +
            "redisBudget={}"
        const val SIGNUP_MARKER = "가입 검증 표식 설정: enabled={}, ttl={}"
        const val SESSION_OBSERVATION = "세션 관측 설정: enabled={}, dailyRecordLimit={}"
    }
}
