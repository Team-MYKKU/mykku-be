package com.example.mykku.email.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.redis.LimitRedisClient
import com.example.mykku.email.adapter.input.web.EmailAuthApi.resetPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.adapter.input.web.EmailAuthApi.verifyCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.wrongCodeFor
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.domain.VerificationPurpose.SIGNUP
import com.example.mykku.email.exception.EmailAuthErrorCode.EMAIL_ALREADY_EXISTS
import com.example.mykku.email.exception.EmailAuthErrorCode.EMAIL_SEND_FAILED
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_VERIFICATION_CODE
import com.example.mykku.email.limit.EmailAuthLimitProperties
import com.example.mykku.email.limit.LimitDecisionLog
import com.example.mykku.util.LogCapture
import com.example.mykku.util.SilentTcpServer
import com.example.mykku.util.UnavailableRedis
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.core.env.Environment
import java.time.Duration

@DisplayName("이메일 인증 한도 관측 모드(기본값) - 카운터·TTL·WARN만 남기고 응답·발송은 지금과 같다 (SEC-01·SEC-04)")
class VerificationLimitObservationControllerTest : EmailAuthLimitControllerTestSupport() {

    override val enforced = false

    @Autowired
    private lateinit var environment: Environment

    private val email = uniqueEmail("observe")

    @Test
    fun `테스트 컨텍스트 설정에는 한도 키가 없어 기본값인 관측 모드와 D6 한도 값이 그대로다`() {
        val bound = Binder.get(environment).bind("email-auth.limit", EmailAuthLimitProperties::class.java)

        assertThat(bound.isBound).isFalse()
        assertThat(EmailAuthLimitProperties().enforce).isFalse()
    }

    @Test
    fun `send-code는 정규화한 주소·목적마다 1시간·24시간 발송 카운터를 1씩 올리고 두 키 모두 창 길이 안의 TTL이 있다`() {
        record(sendCode(email, SIGNUP)).then().statusCode(200)
        record(sendCode(email.uppercase(), SIGNUP)).then().statusCode(200)

        val keys = limitKeys()
        assertThat(keys).hasSize(2).allMatch { it.startsWith("email-auth:limit:send-") }
        assertThat(keys.map { counterValue(it) }).containsOnly("2")
        assertThat(ttlMillis(keys.single { it.contains("send-hour") })).isBetween(1L, HOUR.toMillis())
        assertThat(ttlMillis(keys.single { it.contains("send-day") })).isBetween(HOUR.toMillis(), DAY.toMillis())
        assertThat(keys.joinToString()).doesNotContain(email, email.uppercase())
    }

    @Test
    fun `오입력은 시도·24시간 실패 카운터를 올리고 TTL이 있으며 정답이면 시도 카운터만 지운다`() {
        val code = sentCode()
        repeat(2) { record(verifyCode(email, wrongCodeFor(code, it + 1), SIGNUP)).then().statusCode(400) }

        assertThat(counterValue(key("attempt"))).isEqualTo("2")
        assertThat(ttlMillis(key("attempt"))).isBetween(1L, ATTEMPT_WINDOW.toMillis())
        assertThat(counterValue(key("failure"))).isEqualTo("2")
        assertThat(ttlMillis(key("failure"))).isBetween(ATTEMPT_WINDOW.toMillis(), DAY.toMillis())

        record(verifyCode(email, code, SIGNUP)).then().statusCode(200)
        assertThat(limitKeys().filter { it.contains(":attempt:") }).isEmpty()
        assertThat(counterValue(key("failure"))).isEqualTo("2")
    }

    @Test
    fun `한도를 넘어도 응답과 발송은 그대로이고 한도 WARN에는 마스킹 주소와 purpose만 남는다`() {
        val warnings = LogCapture(LimitDecisionLog::class.java).use { logs ->
            repeat(SENDS_PER_HOUR + 1) { assertBody(record(sendCode(email, SIGNUP)), 200, SENT_CODE_BODY) }
            val code = recordingEmailSender.sentCodes.last().code
            (1..CODE_ATTEMPTS + 1).forEach { offset ->
                assertBody(record(verifyCode(email, wrongCodeFor(code, offset), SIGNUP)), 400, invalidBody())
            }
            assertThat(storedCode(email, SIGNUP)).isEqualTo(code)
            logs.messages(Level.WARN)
        }

        assertThat(recordingEmailSender.sentCodes).hasSize(SENDS_PER_HOUR + 1)
        assertThat(warnings).hasSize(3).allSatisfy { assertMaskedWarning(it) }
    }

    @Test
    fun `관측 모드에서 발송 한도를 넘긴 재발송도 새 코드를 보내므로 시도 카운터를 따로 지운다`() {
        repeat(SENDS_PER_HOUR) { record(sendCode(email, SIGNUP)).then().statusCode(200) }
        val code = recordingEmailSender.sentCodes.last().code
        repeat(2) { record(verifyCode(email, wrongCodeFor(code, it + 1), SIGNUP)).then().statusCode(400) }

        assertBody(record(sendCode(email, SIGNUP)), 200, SENT_CODE_BODY)

        assertThat(recordingEmailSender.sentCodes).hasSize(SENDS_PER_HOUR + 1)
        assertThat(limitKeys().filter { it.contains(":attempt:") }).isEmpty()
    }

    @Test
    fun `가입된 이메일의 회원가입용 발송은 409 EM301이고 발송 카운터를 만들지 않는다`() {
        createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

        record(sendCode(email, SIGNUP)).assertError(EMAIL_ALREADY_EXISTS)

        assertThat(limitKeys()).isEmpty()
    }

    @Test
    fun `메일 발송 실패(500 EM401)와 코드 저장 실패(500 C401)는 발송 카운터를 되돌린다`() {
        record(sendCode(email, PASSWORD_RESET)).then().statusCode(200)
        recordingEmailSender.failNext()

        record(sendCode(email, PASSWORD_RESET)).assertError(EMAIL_SEND_FAILED)
        assertThat(limitKeys().filter { it.contains(":send-") }.map { counterValue(it) }).containsOnly("1")

        withCodeStoreRedis(UnavailableRedis.client(UnavailableRedis.closedPortAddress(), SHORT_TIMEOUT)) {
            record(sendCode(email, PASSWORD_RESET)).assertError(CommonErrorCode.REDIS_CONNECTION_FAILURE)
        }
        assertThat(limitKeys().filter { it.contains(":send-") }.map { counterValue(it) }).containsOnly("1")
        assertThat(limitKeys()).allSatisfy { assertThat(ttlMillis(it)).isPositive() }
    }

    @Test
    fun `메일이 나가지 않은 발송만 있었으면 되돌린 발송 카운터 키를 남기지 않는다`() {
        recordingEmailSender.failNext()
        record(sendCode(email, PASSWORD_RESET)).assertError(EMAIL_SEND_FAILED)

        withCodeStoreRedis(UnavailableRedis.client(UnavailableRedis.closedPortAddress(), SHORT_TIMEOUT)) {
            record(sendCode(email, SIGNUP)).assertError(CommonErrorCode.REDIS_CONNECTION_FAILURE)
        }

        assertThat(limitKeys()).isEmpty()
    }

    @Test
    fun `메일 서버가 요청당 한도 예산보다 오래 걸린 뒤 실패해도(500 EM401) 발송 카운터를 되돌려 키를 남기지 않는다`() {
        recordingEmailSender.failNextAfter(slowerThanBudget())

        record(sendCode(email, PASSWORD_RESET)).assertError(EMAIL_SEND_FAILED)

        assertThat(limitKeys()).isEmpty()
    }

    @Test
    fun `한도용 Redis가 연결을 거부해도 발송·검증·재설정 응답이 같고 fail-open WARN만 남는다`() {
        val warnings = LogCapture(LimitRedisClient::class.java).use { logs ->
            withLimitRedis(UnavailableRedis.client(UnavailableRedis.closedPortAddress(), SHORT_TIMEOUT)) {
                assertFlowsUnchanged(MAX_EXTRA_FOR_REFUSED)
            }
            logs.messages(Level.WARN)
        }

        assertThat(warnings).isNotEmpty().allSatisfy { assertThat(it).doesNotContain(email, "email-auth:limit:") }
    }

    @Test
    fun `한도용 Redis가 응답하지 않아도 같은 응답이고 요청마다 한도 대기는 예산 1초 안에서 끝난다`() {
        SilentTcpServer().use { server ->
            withLimitRedis(UnavailableRedis.client(server.redisAddress, Duration.ofSeconds(30))) {
                assertFlowsUnchanged(BUDGET.plus(SLACK))
            }
        }
    }

    private fun assertFlowsUnchanged(maxElapsed: Duration) {
        createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)
        timed(maxElapsed) { assertBody(record(sendCode(email, PASSWORD_RESET)), 200, SENT_CODE_BODY) }
        val code = recordingEmailSender.sentCodes.single().code
        val wrong = wrongCodeFor(code)
        timed(maxElapsed) { assertBody(record(verifyCode(email, wrong, PASSWORD_RESET)), 400, invalidBody()) }
        timed(maxElapsed) { assertBody(record(resetPassword(email, code, NEW_PASSWORD)), 200, RESET_BODY) }
        assertThat(storedCode(email, PASSWORD_RESET)).isNull()
        EmailAuthApi.login(email, NEW_PASSWORD).then().statusCode(200)
    }

    private fun timed(maxElapsed: Duration, call: () -> Unit) {
        val started = System.nanoTime()
        call()
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(maxElapsed)
    }

    private fun sentCode(): String {
        record(sendCode(email, SIGNUP)).then().statusCode(200)
        return recordingEmailSender.sentCodes.last().code
    }

    private fun key(kind: String): String = limitKeys().single { it.contains(":$kind:") }

    private fun invalidBody(): String = errorBody(INVALID_VERIFICATION_CODE)

    private fun assertMaskedWarning(message: String) {
        assertThat(message).contains("${email.first()}***@example.com/SIGNUP", "관측")
        assertThat(message).doesNotContain(email, "email-auth:limit:", email.substringBefore('@').drop(1))
    }

    private companion object {
        const val SENDS_PER_HOUR = 10
        const val CODE_ATTEMPTS = 5
        val HOUR: Duration = Duration.ofHours(1)
        val DAY: Duration = Duration.ofHours(24)
        val ATTEMPT_WINDOW: Duration = Duration.ofMinutes(10)
        val BUDGET: Duration = Duration.ofSeconds(1)
        val SLACK: Duration = Duration.ofSeconds(1)
        val SHORT_TIMEOUT: Duration = Duration.ofMillis(300)
        val MAX_EXTRA_FOR_REFUSED: Duration = Duration.ofSeconds(1)
    }
}
