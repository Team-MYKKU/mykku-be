package com.example.mykku.email.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.auth.adapter.output.persistence.JwtTokenProviderAdapter
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.observation.AuthObservationTasks
import com.example.mykku.common.observation.AuthObservationTestSupport
import com.example.mykku.config.AuthObservationAsyncConfig
import com.example.mykku.email.adapter.input.web.EmailAuthApi.resetPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.adapter.input.web.EmailAuthApi.verifyCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.wrongCodeFor
import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.domain.VerificationPurpose.SIGNUP
import com.example.mykku.email.exception.EmailAuthErrorCode.EMAIL_ALREADY_EXISTS
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_VERIFICATION_CODE
import com.example.mykku.email.exception.EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED
import com.example.mykku.email.signup.SignupMarkerProperties
import com.example.mykku.email.signup.SignupVerificationMarker
import com.example.mykku.util.ExecutorDrain
import com.example.mykku.util.LogCapture
import com.example.mykku.util.SilentTcpServer
import com.example.mykku.util.UnavailableRedis
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.task.TaskExecutor
import org.springframework.core.task.TaskRejectedException
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.transaction.support.TransactionSynchronizationUtils
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.crypto.spec.SecretKeySpec

@DisplayName("가입 검증 표식 - verify-code(SIGNUP) 성공 때 저장하고 signup 커밋 뒤 확인 로그만 남긴다, 응답은 그대로 (SEC-06 1단계)")
class SignupVerificationMarkerControllerTest : AuthObservationTestSupport() {

    @Autowired
    private lateinit var markerProperties: SignupMarkerProperties

    @Autowired
    private lateinit var jwtTokenProviderAdapter: JwtTokenProviderAdapter

    private val email = "Marker-${UUID.randomUUID().toString().take(8)}@Example.com"

    private val markerKey = "email-auth:signup-verified:${email.lowercase()}"

    @Test
    fun `회원가입 코드 검증에 성공하면 소문자 이메일 키에 검증 시각과 이메일 원문을 24시간 TTL로 남긴다`() {
        val before = System.currentTimeMillis()
        verifySignupCode(email)
        val after = System.currentTimeMillis()

        assertThat(keysMatching(MARKER_KEYS)).containsExactly(markerKey)
        val (verifiedAt, original) = checkNotNull(stringValue(markerKey)).split(' ', limit = 2)
        assertThat(original).isEqualTo(email)
        assertThat(verifiedAt.toLong()).isBetween(before, after)
        assertThat(ttlMillis(markerKey))
            .isGreaterThan(DAY.minusMinutes(1).toMillis())
            .isLessThanOrEqualTo(DAY.toMillis())
    }

    @Test
    fun `같은 주소를 다시 검증하면 처음 검증 시각과 원문은 그대로 두고 TTL만 24시간으로 다시 늘린다`() {
        verifySignupCode(email)
        val first = stringValue(markerKey)
        redissonClient.getBucket<String>(markerKey).expire(Duration.ofMinutes(1))

        verifySignupCode(email.lowercase())

        assertThat(stringValue(markerKey)).isEqualTo(first)
        assertThat(ttlMillis(markerKey)).isGreaterThan(DAY.minusMinutes(1).toMillis())
    }

    @Test
    fun `가입 뒤 확인 작업 전에 같은 주소를 다시 검증해도 가입 전 검증이 있었으므로 표식 있음으로 센다`() {
        verifySignupCode(email)
        val laterCode = sentCode(email, SIGNUP)

        val logs = captureMarkerLogs { signUpThenVerifyBeforeCheck(laterCode) }

        assertThat(logs.getValue(Level.WARN)).isEmpty()
        assertThat(logs.getValue(Level.INFO)).singleElement().asString().contains("marker=present")
    }

    @Test
    fun `검증 없이 가입한 뒤 확인 작업 전에 남은 코드를 검증하면 그 표식은 가입 뒤 것이라 표식 없음으로 센다`() {
        val code = sentCode(email, SIGNUP)

        val logs = captureMarkerLogs { signUpThenVerifyBeforeCheck(code) }

        assertThat(logs.getValue(Level.INFO)).isEmpty()
        assertThat(logs.getValue(Level.WARN)).singleElement().asString().contains("marker=absent")
        assertThat(keysMatching(MARKER_KEYS)).isEmpty()
    }

    @Test
    fun `비밀번호 재설정용 검증과 재설정, 틀리거나 없는 회원가입 코드 검증은 표식을 남기지 않는다`() {
        createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)
        verifyCode(email, sentCode(email, PASSWORD_RESET), PASSWORD_RESET).then().statusCode(200)
        resetPassword(email, sentCode(email, PASSWORD_RESET), NEW_PASSWORD).then().statusCode(200)
        val other = uniqueEmail("marker-miss")

        verifyCode(other, UNSENT_CODE, SIGNUP).assertError(VERIFICATION_CODE_EXPIRED)
        verifyCode(other, wrongCodeFor(sentCode(other, SIGNUP)), SIGNUP).assertError(INVALID_VERIFICATION_CODE)

        assertThat(keysMatching(MARKER_KEYS)).isEmpty()
    }

    @Test
    fun `검증한 뒤 같은 이메일로 가입하면 200이고 커밋 뒤 표식을 지우며 표식 있음을 INFO로만 남긴다`() {
        verifySignupCode(email)

        val logs = captureMarkerLogs { assertSignedUp(signup(email)) }

        assertThat(keysMatching(MARKER_KEYS)).isEmpty()
        assertThat(logs.getValue(Level.WARN)).isEmpty()
        assertThat(logs.getValue(Level.INFO)).singleElement().asString()
            .contains("marker=present", "sameOriginal=true", "email=M***@Example.com", "userAgent=$USER_AGENT")
            .doesNotContain(email, email.lowercase())
    }

    @Test
    fun `검증 없이 가입해도 200이고 표식 없음을 마스킹 이메일과 User-Agent로 WARN 한 줄만 남긴다`() {
        val logs = captureMarkerLogs { assertSignedUp(signup(email)) }

        assertThat(logs.getValue(Level.INFO)).isEmpty()
        assertThat(logs.getValue(Level.WARN)).singleElement().asString()
            .contains("marker=absent", "email=M***@Example.com", "userAgent=$USER_AGENT")
            .doesNotContain(email, email.lowercase())
    }

    @Test
    fun `검증 때와 대소문자만 다른 이메일로 가입해도 200이고 같은 표식을 찾아 sameOriginal=false로 남긴다`() {
        verifySignupCode(email)

        val logs = captureMarkerLogs { assertSignedUp(signup(email.lowercase())) }

        assertThat(keysMatching(MARKER_KEYS)).isEmpty()
        assertThat(logs.getValue(Level.INFO)).singleElement().asString()
            .contains("marker=present", "sameOriginal=false")
    }

    @Test
    fun `이미 가입된 이메일의 409와 형식 오류 400으로 끝난 가입은 표식을 읽지도 지우지도 않는다`() {
        verifySignupCode(email)
        val marker = stringValue(markerKey)
        createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

        val logs = captureMarkerLogs {
            signup(email).assertError(EMAIL_ALREADY_EXISTS)
            signup(email, INVALID_PASSWORD).then()
                .statusCode(400)
                .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
        }

        assertThat(observationTasks.submitted).isZero()
        assertThat(stringValue(markerKey)).isNotNull().isEqualTo(marker)
        assertThat(logs.values.flatten()).isEmpty()
    }

    @Test
    fun `가입이 커밋 전 토큰 발급에서 실패해 롤백되면 500 C402이고 표식을 읽지도 지우지도 않으며 확인 작업도 없다`() {
        verifySignupCode(email)
        val marker = stringValue(markerKey)

        val response = withBrokenSigningKey { signup(email) }

        response.then().statusCode(500).body("code", equalTo(CommonErrorCode.INTERNAL_SERVER_ERROR.code))
        awaitObservationIdle()
        assertThat(observationTasks.submitted).isZero()
        assertThat(stringValue(markerKey)).isNotNull().isEqualTo(marker)
        assertThat(memberJpaRepository.findByEmail(email)).isNull()
    }

    @Test
    fun `표식을 끄면 검증해도 표식을 남기지 않고 가입 뒤 확인 작업도 맡기지 않는다`() {
        markerProperties.enabled = false
        try {
            verifySignupCode(email)
            assertSignedUp(signup(email))
        } finally {
            markerProperties.enabled = true
        }

        assertThat(keysMatching(MARKER_KEYS)).isEmpty()
        assertThat(observationTasks.submitted).isZero()
    }

    @Test
    fun `전용 Redis가 연결을 거부해도 검증과 가입 응답이 같고 가입 확인은 표식 없음이 아니라 조회 실패로 남는다`() {
        val logs = captureMarkerLogs {
            withLimitRedis(UnavailableRedis.client(UnavailableRedis.closedPortAddress(), SHORT_TIMEOUT)) {
                verifyWithinBudgetThenSignUp()
            }
        }

        assertThat(logs.getValue(Level.WARN)).singleElement().asString()
            .contains("marker=unknown").doesNotContain("marker=absent")
        assertThat(keysMatching(MARKER_KEYS)).isEmpty()
    }

    @Test
    fun `전용 Redis가 응답하지 않아도 검증은 요청당 예산 안에서 끝나고 가입은 요청 스레드에서 한도용 Redis를 부르지 않는다`() {
        val callers = CopyOnWriteArrayList<String>()
        SilentTcpServer().use { server ->
            withLimitRedis(recordingCallers(UnavailableRedis.client(server.redisAddress, SILENT_TIMEOUT), callers)) {
                assertSignupLeavesRequestThread(callers)
            }
        }
    }

    @Test
    fun `전용 Redis가 응답하지 않는 동안 가입이 이어져도 코드 발송과 검증은 요청당 예산 안에서 끝난다`() {
        SilentTcpServer().use { server ->
            withLimitRedis(UnavailableRedis.client(server.redisAddress, SILENT_TIMEOUT)) {
                signUpRepeatedlyThenVerifyWithinBudget()
            }
        }
    }

    @Test
    fun `관측 실행기가 가득 차도 가입 응답은 같고 작업을 버린 WARN만 남으며 커밋 뒤 예외 로그가 없다`() {
        val release = CountDownLatch(1)
        val saturated = AuthObservationAsyncConfig.observationExecutor(1, 1).apply { initialize() }
        try {
            saturated.execute { release.await(GATE_SECONDS, TimeUnit.SECONDS) }
            saturated.execute { }
            val (discards, spring) = signUpCapturing(AuthObservationAsyncConfig::class.java, saturated)
            assertThat(discards).singleElement().asString().contains("버립니다", "queueCapacity=1")
            assertThat(spring).isEmpty()
        } finally {
            ExecutorDrain.releaseAndShutdown(saturated, release, Duration.ofSeconds(GATE_SECONDS))
        }
    }

    @Test
    fun `관측 실행기가 작업을 받지 않고 예외를 던져도 가입 응답은 같고 WARN만 남으며 커밋 뒤 예외 로그가 없다`() {
        val rejecting = TaskExecutor { throw TaskRejectedException("관측 실행기 거부 주입") }

        val (warnings, spring) = signUpCapturing(AuthObservationTasks::class.java, rejecting)

        assertThat(warnings).singleElement().asString()
            .contains("task=signup-marker-check", "cause=TaskRejectedException")
        assertThat(spring).isEmpty()
    }

    private fun signUpThenVerifyBeforeCheck(code: String) {
        val held = HeldTaskExecutor()
        withObservationExecutor(held) {
            assertSignedUp(signup(email))
            assertBody(verifyCode(email, code, SIGNUP), 200, VERIFIED_BODY)
        }
        held.runAll()
    }

    private fun verifyWithinBudgetThenSignUp() {
        val code = sentCode(email, SIGNUP)
        timed(BUDGET.plus(SLACK)) { assertBody(verifyCode(email, code, SIGNUP), 200, VERIFIED_BODY) }
        assertSignedUp(signup(email))
        awaitObservationIdle()
    }

    private fun assertSignupLeavesRequestThread(callers: MutableList<String>) {
        val code = sentCode(email, SIGNUP)
        timed(BUDGET.plus(SLACK)) { assertBody(verifyCode(email, code, SIGNUP), 200, VERIFIED_BODY) }
        callers.clear()
        timed(SLACK) { assertSignedUp(signup(email)) }
        await().atMost(Duration.ofSeconds(5)).until { callers.isNotEmpty() }
        assertThat(callers.toList()).allSatisfy { assertThat(it).startsWith(OBSERVATION_THREAD_PREFIX) }
        awaitObservationIdle()
    }

    private fun signUpRepeatedlyThenVerifyWithinBudget() {
        repeat(SIGNUP_BURST) { assertSignedUp(signup(uniqueEmail("burst-$it"))) }
        timed(BUDGET.plus(SLACK)) { assertBody(sendCode(email, SIGNUP), 200, SENT_CODE_BODY) }
        val code = recordingEmailSender.sentCodes.last().code
        timed(BUDGET.plus(SLACK)) { assertBody(verifyCode(email, code, SIGNUP), 200, VERIFIED_BODY) }
        awaitObservationIdle()
    }

    private fun signUpCapturing(warnSource: Class<*>, executor: TaskExecutor): Pair<List<String>, List<String>> {
        val warnings = LogCapture(warnSource)
        val spring = LogCapture(TransactionSynchronizationUtils::class.java)
        try {
            withObservationExecutor(executor) { assertSignedUp(signup(email)) }
            return warnings.messages(Level.WARN) to spring.messages(Level.ERROR)
        } finally {
            warnings.close()
            spring.close()
        }
    }

    private fun <T> withBrokenSigningKey(block: () -> T): T {
        val signingKey = ReflectionTestUtils.getField(jwtTokenProviderAdapter, SECRET_KEY_FIELD)
        ReflectionTestUtils.setField(jwtTokenProviderAdapter, SECRET_KEY_FIELD, WEAK_KEY)
        try {
            return block()
        } finally {
            ReflectionTestUtils.setField(jwtTokenProviderAdapter, SECRET_KEY_FIELD, signingKey)
        }
    }

    private fun captureMarkerLogs(block: () -> Unit): Map<Level, List<String>> =
        LogCapture(SignupVerificationMarker::class.java).use { logs ->
            block()
            awaitObservationIdle()
            mapOf(Level.INFO to logs.messages(Level.INFO), Level.WARN to logs.messages(Level.WARN))
        }

    private fun verifySignupCode(address: String) {
        assertBody(verifyCode(address, sentCode(address, SIGNUP), SIGNUP), 200, VERIFIED_BODY)
    }

    private fun sentCode(address: String, purpose: VerificationPurpose): String {
        sendCode(address, purpose).then().statusCode(200)
        return recordingEmailSender.sentCodes.last { it.to == address && it.purpose == purpose }.code
    }

    private fun signup(address: String, password: String = SIGNUP_PASSWORD): Response =
        RestAssured.given()
            .contentType(ContentType.JSON)
            .header("User-Agent", USER_AGENT)
            .body(mapOf("email" to address, "password" to password))
            .`when`()
            .post("/api/v1/email-auth/signup")

    private fun assertSignedUp(response: Response) {
        response.then()
            .statusCode(200)
            .body("message", equalTo("회원가입이 완료되었습니다"))
            .body("data.isExistingUser", equalTo(false))
    }

    private class HeldTaskExecutor : TaskExecutor {
        private val held = CopyOnWriteArrayList<Runnable>()

        override fun execute(task: Runnable) {
            held.add(task)
        }

        fun runAll() {
            held.forEach { it.run() }
        }
    }

    private companion object {
        const val USER_AGENT = "mykku-test-agent/1.0"
        const val SIGNUP_PASSWORD = "Password123!"
        const val INVALID_PASSWORD = "short"
        const val UNSENT_CODE = "123456"
        const val SIGNUP_BURST = 4
        const val GATE_SECONDS = 20L
        const val SECRET_KEY_FIELD = "secretKey"
        val WEAK_KEY = SecretKeySpec(ByteArray(1), "HmacSHA256")
        val DAY: Duration = Duration.ofHours(24)
    }
}
