package com.example.mykku.email.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.redis.LimitRedisClient
import com.example.mykku.common.redis.RedisCallBudget
import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.resetPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.adapter.input.web.EmailAuthApi.verifyCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.wrongCodeFor
import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.domain.VerificationPurpose.SIGNUP
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_VERIFICATION_CODE
import com.example.mykku.email.exception.EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED
import com.example.mykku.email.limit.VerificationAttemptLimiter
import com.example.mykku.email.limit.VerificationSubject
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.LogCapture
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@DisplayName("승인된 동작(D6 강제 모드 켬) - 인증 코드 시도 5회·24시간 실패 20회 상한, 응답은 기존 EM102·EM101만 (SEC-01)")
class VerificationAttemptLimitEnforcementTest : EmailAuthLimitControllerTestSupport() {

    override val enforced = true

    @Autowired
    private lateinit var attemptLimiter: VerificationAttemptLimiter

    private val email = uniqueEmail("attempt")

    @ParameterizedTest(name = "4번 틀린 뒤 정답 200 - {0}")
    @EnumSource(Endpoint::class)
    fun `4번 틀린 뒤 정답은 지금처럼 200이다`(endpoint: Endpoint) {
        val code = prepare(endpoint)

        (1..4).forEach { submit(endpoint, wrongCodeFor(code, it)).assertError(INVALID_VERIFICATION_CODE) }

        submit(endpoint, code).then().statusCode(200)
    }

    @ParameterizedTest(name = "5번째까지 EM102, 그 뒤 정답도 EM101 - {0}")
    @EnumSource(Endpoint::class)
    fun `5번째까지 오입력은 400 EM102이고 5번째에 코드가 폐기되어 그 뒤에는 정답도 400 EM101이다`(endpoint: Endpoint) {
        val code = prepare(endpoint)

        (1..5).forEach { offset ->
            assertBody(submit(endpoint, wrongCodeFor(code, offset)), 400, errorBody(INVALID_VERIFICATION_CODE))
        }

        assertThat(storedCode(email, endpoint.purpose)).isNull()
        assertBody(submit(endpoint, code), 400, errorBody(VERIFICATION_CODE_EXPIRED))
        assertThat(recordingEmailSender.sentCodes).hasSize(1)
    }

    @Test
    fun `72바이트를 넘는 재설정의 C101은 코드를 남기지만 시도 1회로 세어 5번 뒤에는 맞는 코드도 EM101이고 실패 수는 늘지 않는다`() {
        saveMember()
        val code = sentCode(email, PASSWORD_RESET)

        repeat(5) { assertBody(record(resetPassword(email, code, OVER_MAX_BYTES)), 400, INVALID_INPUT_BODY) }

        assertThat(storedCode(email, PASSWORD_RESET)).isEqualTo(code)
        assertThat(limitKeys().filter { it.contains(":failure:") }).isEmpty()
        assertBody(record(resetPassword(email, code, NEW_PASSWORD)), 400, errorBody(VERIFICATION_CODE_EXPIRED))
        assertThat(storedCode(email, PASSWORD_RESET)).isNull()
    }

    @Test
    fun `시도 한도로 코드가 폐기된 뒤 다시 받은 새 코드로는 200이다`() {
        val code = sentCode(email, SIGNUP)
        (1..5).forEach { failVerify(email, code, it) }

        val resent = sentCode(email, SIGNUP)

        record(verifyCode(email, resent, SIGNUP)).then().statusCode(200)
    }

    @Test
    fun `한도용 Redis의 키 삭제 명령이 실패해도 재발송 예약이 같은 호출에서 시도 카운터를 지워 새 정답 코드는 200이다`() {
        val code = sentCode(email, SIGNUP)
        (1..5).forEach { failVerify(email, code, it) }

        val resent = withLimitRedisCallFailing(KEY_COMMANDS) { sentCode(email, SIGNUP) }

        assertThat(limitKeys().filter { it.contains(":attempt:") }).isEmpty()
        record(verifyCode(email, resent, SIGNUP)).then().statusCode(200)
    }

    @Test
    fun `발송 예약 호출이 실패해도(fail-open) 시도 카운터를 따로 지워 새 정답 코드는 200이다`() {
        val code = sentCode(email, SIGNUP)
        (1..5).forEach { failVerify(email, code, it) }

        val resent = withLimitRedisCallFailing(SCRIPT_CALLS) { sentCode(email, SIGNUP) }

        assertThat(limitKeys().filter { it.contains(":attempt:") }).isEmpty()
        record(verifyCode(email, resent, SIGNUP)).then().statusCode(200)
    }

    @Test
    fun `대소문자·악센트만 다른 주소는 같은 시도 카운터를 써서 변형 주소로 받은 정답 코드도 한도 뒤에는 400 EM101이다`() {
        val base = "emile-${email.substringBefore('@')}@example.com"
        val variant = "ÉMILE-${email.substringBefore('@').uppercase()}@Example.com"
        val code = sentCode(base, SIGNUP)
        val variantCode = sentCode(variant, SIGNUP)

        (1..5).forEach { failVerify(base, code, it) }

        record(verifyCode(variant, variantCode, SIGNUP)).assertError(VERIFICATION_CODE_EXPIRED)
        assertThat(storedCode(variant, SIGNUP)).isNull()
    }

    @Test
    fun `동시에 보낸 오입력 50건 중 비교까지 간 400 EM102는 5건 이하이고 나머지는 400 EM101이다`() {
        val code = sentCode(email, SIGNUP)
        fillConnectionPool(POOL_FILL)

        val responses = concurrently(PARALLEL) { verifyCode(email, wrongCodeFor(code, it + 1), SIGNUP) }

        val codes = responses.map { it.path<String>("code") }
        val compared = codes.count { it == INVALID_VERIFICATION_CODE.code }
        assertThat(responses.map { it.statusCode }).containsOnly(400)
        assertThat(compared).isBetween(1, 5)
        assertThat(codes.count { it == VERIFICATION_CODE_EXPIRED.code }).isEqualTo(PARALLEL - compared)
        record(verifyCode(email, code, SIGNUP)).assertError(VERIFICATION_CODE_EXPIRED)
    }

    @Test
    fun `5번째 오입력이 코드를 읽은 뒤 재발송이 끼어들면 compare-and-delete가 새 코드를 지우지 않아 새 코드로 200이다`() {
        val oldCode = sentCode(email, SIGNUP)
        (1..4).forEach { record(verifyCode(email, wrongCodeFor(oldCode, it), SIGNUP)) }
        val budget = RedisCallBudget.of(Duration.ofSeconds(1))
        val fifth = attemptLimiter.begin(VerificationSubject(email, SIGNUP), oldCode, budget)

        val newCode = resendUntilDifferent(oldCode)
        val skippedLimitCalls = limitClientWarnings { attemptLimiter.fail(fifth, budget) }

        assertThat(fifth.attempts).isEqualTo(5L)
        assertThat(skippedLimitCalls).isEmpty()
        assertThat(counterValue(limitKeys().single { it.contains(":failure:") })).isEqualTo("5")
        assertThat(storedCode(email, SIGNUP)).isEqualTo(newCode)
        record(verifyCode(email, newCode, SIGNUP)).then().statusCode(200)
    }

    @Test
    fun `24시간 누적 실패 20회 경계 - 19회까지는 정답이 200이고 20회째 오입력이 코드를 폐기해 그 뒤 새 코드도 400 EM101이다`() {
        repeat(4) { failWithFreshCode(4) }
        val fifthCode = failWithFreshCode(3)
        record(verifyCode(email, fifthCode, SIGNUP)).then().statusCode(200)

        val sixthCode = failWithFreshCode(1)

        assertThat(storedCode(email, SIGNUP)).isNull()
        record(verifyCode(email, sixthCode, SIGNUP)).assertError(VERIFICATION_CODE_EXPIRED)
        val seventhCode = sentCode(email, SIGNUP)
        record(verifyCode(email, seventhCode, SIGNUP)).assertError(VERIFICATION_CODE_EXPIRED)
        assertThat(storedCode(email, SIGNUP)).isNull()
    }

    @Test
    fun `가장자리 ① - 제3자가 피해자 코드로 5번 틀리면 반복하지 않은 피해자도 정답 코드로 재설정하면 400 EM101이고 비밀번호가 그대로다`() {
        val victim = saveMember()
        val victimCode = sentCode(email, PASSWORD_RESET)

        (1..5).forEach { record(resetPassword(email, wrongCodeFor(victimCode, it), NEW_PASSWORD, ATTACKER)) }

        record(resetPassword(email, victimCode, NEW_PASSWORD, VICTIM)).assertError(VERIFICATION_CODE_EXPIRED)
        assertThat(storedPassword(victim)).isEqualTo(victim.password)
    }

    @Test
    fun `가장자리 ② - 24시간 누적 실패가 20회에 이르면 그동안 피해자가 새로 받은 코드로 재설정해도 400 EM101이다`() {
        val victim = saveMember()
        repeat(4) {
            val code = sentCode(email, PASSWORD_RESET)
            (1..5).forEach { record(resetPassword(email, wrongCodeFor(code, it), NEW_PASSWORD, ATTACKER)) }
        }

        val victimCode = sentCode(email, PASSWORD_RESET)

        record(resetPassword(email, victimCode, NEW_PASSWORD, VICTIM)).assertError(VERIFICATION_CODE_EXPIRED)
        assertThat(storedPassword(victim)).isEqualTo(victim.password)
        record(login(email, OLD_PASSWORD)).then().statusCode(200)
    }

    @Test
    fun `가장자리 ③ - 4번 틀린 뒤 정답을 거의 동시에 두 번 내면 늦게 카운터를 올린 쪽은 정답이어도 400 EM101이다`() {
        val code = sentCode(email, SIGNUP)
        (1..4).forEach { record(verifyCode(email, wrongCodeFor(code, it), SIGNUP)) }
        val budget = RedisCallBudget.of(Duration.ofSeconds(1))

        val earlier = attemptLimiter.begin(VerificationSubject(email, SIGNUP), code, budget)

        assertThat(earlier.rejected).isFalse()
        record(verifyCode(email, code, SIGNUP)).assertError(VERIFICATION_CODE_EXPIRED)
        assertThat(storedCode(email, SIGNUP)).isNull()
    }

    @Test
    fun `X-Forwarded-For 값을 요청마다 바꿔도 같은 주소의 시도 한도가 그대로 적용된다`() {
        val code = sentCode(email, SIGNUP)

        (1..5).forEach { offset ->
            failVerify(email, code, offset, mapOf("X-Forwarded-For" to "198.51.100.$offset"))
        }

        record(verifyCode(email, code, SIGNUP, VICTIM)).assertError(VERIFICATION_CODE_EXPIRED)
    }

    private fun submit(endpoint: Endpoint, code: String): Response = record(endpoint.call(email, code))

    private fun failVerify(address: String, code: String, offset: Int, headers: Map<String, String> = emptyMap()) {
        record(verifyCode(address, wrongCodeFor(code, offset), SIGNUP, headers)).assertError(INVALID_VERIFICATION_CODE)
    }

    private fun prepare(endpoint: Endpoint): String {
        if (endpoint.purpose == PASSWORD_RESET) {
            saveMember()
        }
        return sentCode(email, endpoint.purpose)
    }

    private fun failWithFreshCode(failures: Int): String {
        val code = sentCode(email, SIGNUP)
        (1..failures).forEach { record(verifyCode(email, wrongCodeFor(code, it), SIGNUP)).then().statusCode(400) }
        return code
    }

    private fun limitClientWarnings(call: () -> Unit): List<String> =
        LogCapture(LimitRedisClient::class.java).use { logs ->
            call()
            logs.messages(Level.WARN)
        }

    private fun resendUntilDifferent(oldCode: String): String {
        repeat(MAX_RESENDS) {
            val code = sentCode(email, SIGNUP)
            if (code != oldCode) return code
        }
        throw AssertionError("재발송 코드가 계속 이전 코드와 같다")
    }

    private fun sentCode(address: String, purpose: VerificationPurpose): String {
        assertBody(record(sendCode(address, purpose)), 200, SENT_CODE_BODY)
        return recordingEmailSender.sentCodes.last { it.to == address && it.purpose == purpose }.code
    }

    private fun concurrently(count: Int, call: (Int) -> Response): List<Response> {
        val executor = Executors.newFixedThreadPool(count)
        val start = CountDownLatch(1)
        try {
            val futures = List(count) { index -> executor.submit(Callable { start.await(); call(index) }) }
            start.countDown()
            return futures.map { record(it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)) }
        } finally {
            executor.shutdownNow()
        }
    }

    private fun saveMember(): MemberJpaEntity = createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

    enum class Endpoint(val purpose: VerificationPurpose) {
        VERIFY_CODE(SIGNUP) {
            override fun call(email: String, code: String): Response = verifyCode(email, code, SIGNUP)
        },
        RESET_PASSWORD(PASSWORD_RESET) {
            override fun call(email: String, code: String): Response = resetPassword(email, code, NEW_PASSWORD)
        };

        abstract fun call(email: String, code: String): Response
    }

    private companion object {
        const val PARALLEL = 50
        const val POOL_FILL = 10
        const val MAX_RESENDS = 5
        const val TIMEOUT_SECONDS = 30L
        val ATTACKER = mapOf("X-Forwarded-For" to "203.0.113.66")
        val VICTIM = mapOf("X-Forwarded-For" to "198.51.100.7")
        val OVER_MAX_BYTES = "Aa1!" + "a".repeat(69)
        val INVALID_INPUT_BODY =
            """{"code":"${CommonErrorCode.INVALID_INPUT.code}","message":"${CommonErrorCode.INVALID_INPUT.message}"}"""
    }
}
