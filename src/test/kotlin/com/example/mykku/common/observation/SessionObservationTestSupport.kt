package com.example.mykku.common.observation

import ch.qos.logback.classic.Level
import com.example.mykku.auth.adapter.input.web.SessionApi
import com.example.mykku.auth.adapter.input.web.SessionApi.IssuedTokens
import com.example.mykku.auth.adapter.output.observation.SessionObservationAdapter
import com.example.mykku.auth.adapter.output.observation.SessionObservationProperties
import com.example.mykku.auth.adapter.output.observation.SessionObservationRecorder
import com.example.mykku.auth.config.JwtProperties
import com.example.mykku.email.adapter.input.web.EmailAuthApi
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.LogCapture
import io.restassured.response.Response
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.redisson.client.codec.StringCodec
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationEventPublisher
import org.springframework.test.util.ReflectionTestUtils
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant

abstract class SessionObservationTestSupport : AuthObservationTestSupport() {

    @Autowired
    protected lateinit var observationProperties: SessionObservationProperties

    @Autowired
    protected lateinit var jwtProperties: JwtProperties

    @Autowired
    private lateinit var sessionObservationAdapter: SessionObservationAdapter

    protected open val observationEnabled: Boolean = true

    protected val email: String = EmailAuthApi.uniqueEmail("session-observe")

    private val defaults = SessionObservationProperties()

    @BeforeEach
    fun applyObservationMode() {
        observationProperties.enabled = observationEnabled
    }

    @AfterEach
    fun restoreObservationProperties() {
        observationProperties.enabled = defaults.enabled
        observationProperties.assumedMaxSessionAge = defaults.assumedMaxSessionAge
        observationProperties.dailyRecordLimit = defaults.dailyRecordLimit
    }

    protected fun emailMember(address: String = email): MemberJpaEntity =
        createAndSaveEmailMember(address, passwordEncoder.encode(OLD_PASSWORD)!!)

    protected fun emailLogin(address: String = email, password: String = OLD_PASSWORD): IssuedTokens =
        observed(EmailAuthApi.login(address, password))

    protected fun emailSignup(address: String = email): IssuedTokens =
        observed(EmailAuthApi.signup(address, OLD_PASSWORD))

    protected fun refreshed(refreshToken: String): IssuedTokens = observed(SessionApi.refresh(refreshToken))

    private fun observed(response: Response): IssuedTokens {
        val tokens = SessionApi.tokensOf(response.then().statusCode(200).extract().response())
        awaitObservationIdle()
        return tokens
    }

    protected fun awaitNextSecond() {
        val now = Instant.now().epochSecond
        await().atMost(Duration.ofSeconds(3)).until { Instant.now().epochSecond > now }
    }

    protected fun runSessionFlows() {
        emailSignup()
        val issued = emailLogin()
        refreshed(issued.refresh)
        assertBody(SessionApi.logout(issued.access, DEVICE_ID), 200, LOGOUT_BODY)
        assertBody(SessionApi.changePassword(issued.access, OLD_PASSWORD, NEW_PASSWORD), 200, PASSWORD_CHANGED_BODY)
        resetThenIssueTemporaryPassword(SLACK)
        awaitObservationIdle()
    }

    protected fun resetThenIssueTemporaryPassword(within: Duration) {
        timed(within) { assertBody(EmailAuthApi.sendCode(email, PASSWORD_RESET), 200, SENT_CODE_BODY) }
        val code = recordingEmailSender.sentCodes.last { it.to == email }.code
        timed(within) { assertBody(EmailAuthApi.resetPassword(email, code, OTHER_PASSWORD), 200, RESET_BODY) }
        timed(within) { assertBody(EmailAuthApi.sendTemporaryPassword(email), 200, TEMPORARY_BODY) }
    }

    protected fun tokenKey(token: String): String = "auth:session-observe:token:${sha256(token)}"

    protected fun familyKey(family: String): String = "auth:session-observe:family:$family"

    protected fun familyOf(token: String): String? = stringValue(tokenKey(token))

    protected fun familyHash(family: String): Map<String, String> =
        redissonClient.getMap<String, String>(familyKey(family), StringCodec.INSTANCE).readAllMap()

    protected fun observationKeys(): List<String> = keysMatching(SESSION_KEYS)

    protected fun observationLogs(block: () -> Unit): ObservationLogs =
        LogCapture(SessionObservationRecorder::class.java).use { logs ->
            block()
            awaitObservationIdle()
            ObservationLogs(logs.messages(Level.INFO), logs.messages(Level.WARN))
        }

    protected fun <T> recordingPublishes(block: () -> T): List<TransactionRecordingPublisher.Published> {
        val original = ReflectionTestUtils.getField(sessionObservationAdapter, PUBLISHER_FIELD)
            as ApplicationEventPublisher
        val recording = TransactionRecordingPublisher(original)
        ReflectionTestUtils.setField(sessionObservationAdapter, PUBLISHER_FIELD, recording)
        try {
            block()
        } finally {
            ReflectionTestUtils.setField(sessionObservationAdapter, PUBLISHER_FIELD, original)
        }
        return recording.published
    }

    data class ObservationLogs(val info: List<String>, val warn: List<String>)

    protected companion object {
        const val SESSION_KEYS = "auth:session-observe:*"
        const val OTHER_PASSWORD = "otherPassword123!"
        const val DEVICE_ID = "observe-device-1"
        const val LOGOUT_BODY = """{"message":"로그아웃 되었습니다","data":{}}"""
        const val PASSWORD_CHANGED_BODY = """{"message":"비밀번호가 변경되었습니다","data":{}}"""
        private const val PUBLISHER_FIELD = "applicationEventPublisher"

        fun sha256(value: String): String =
            MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
