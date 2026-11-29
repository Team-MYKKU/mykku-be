package com.example.mykku.email.adapter.input.web

import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.adapter.input.web.EmailAuthApi.verifyCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.wrongCodeFor
import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.domain.VerificationPurpose.SIGNUP
import com.example.mykku.email.exception.EmailAuthErrorCode.EMAIL_ALREADY_EXISTS
import com.example.mykku.email.exception.EmailAuthErrorCode.EMAIL_SEND_FAILED
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_VERIFICATION_CODE
import com.example.mykku.email.exception.EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED
import com.example.mykku.util.UnavailableRedis
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Duration

@DisplayName("승인된 동작(D6 강제 모드 켬) - send-code 발송 상한 1시간 10통·24시간 20통, 넘으면 같은 200에 메일·새 코드 없음 (SEC-01·SEC-04)")
class VerificationSendLimitEnforcementTest : EmailAuthLimitControllerTestSupport() {

    override val enforced = true

    private val email = uniqueEmail("send")

    @Test
    fun `1시간 10통을 넘긴 요청은 같은 200 본문이지만 메일·새 코드가 없고 기존 코드·남은 TTL·시도 카운터가 그대로다`() {
        repeat(PER_HOUR) { send() }
        val code = lastSentCode()
        (1..2).forEach { offset ->
            record(verifyCode(email, wrongCodeFor(code, offset), SIGNUP)).assertError(INVALID_VERIFICATION_CODE)
        }
        val ttlBefore = codeTtlMillis()

        assertBody(record(sendCode(email, SIGNUP)), 200, SENT_CODE_BODY)

        assertThat(recordingEmailSender.sentCodes).hasSize(PER_HOUR)
        assertThat(storedCode(email, SIGNUP)).isEqualTo(code)
        assertThat(codeTtlMillis()).isPositive().isLessThanOrEqualTo(ttlBefore)
        assertThat(counterValue(limitKey("attempt"))).isEqualTo("2")
    }

    @Test
    fun `1시간 창이 지나도 24시간 20통을 넘기면 발송하지 않는다`() {
        repeat(PER_HOUR) { send() }
        endHourWindow()
        repeat(PER_HOUR) { send() }
        endHourWindow()

        assertBody(record(sendCode(email, SIGNUP)), 200, SENT_CODE_BODY)

        assertThat(recordingEmailSender.sentCodes).hasSize(PER_DAY)
        assertThat(counterValue(limitKey("send-day"))).isEqualTo(PER_DAY.toString())
    }

    @Test
    fun `메일 발송 실패(500 EM401)와 코드 저장 실패(500 C401)는 한도를 쓰지 않아 그 뒤에도 10통이 나간다`() {
        recordingEmailSender.failNext()
        record(sendCode(email, SIGNUP)).assertError(EMAIL_SEND_FAILED)
        withCodeStoreRedis(UnavailableRedis.client(UnavailableRedis.closedPortAddress(), SHORT_TIMEOUT)) {
            record(sendCode(email, SIGNUP)).assertError(CommonErrorCode.REDIS_CONNECTION_FAILURE)
        }

        repeat(PER_HOUR) { send() }
        assertBody(record(sendCode(email, SIGNUP)), 200, SENT_CODE_BODY)

        assertThat(recordingEmailSender.sentCodes).hasSize(PER_HOUR)
    }

    @Test
    fun `메일 서버가 요청당 한도 예산보다 오래 걸린 뒤 실패해도(500 EM401) 한도를 쓰지 않아 그 뒤 10통째가 나간다`() {
        repeat(PER_HOUR - 1) { send() }
        recordingEmailSender.failNextAfter(slowerThanBudget())
        record(sendCode(email, SIGNUP)).assertError(EMAIL_SEND_FAILED)

        send()

        assertThat(recordingEmailSender.sentCodes).hasSize(PER_HOUR)
        assertThat(counterValue(limitKey("send-hour"))).isEqualTo(PER_HOUR.toString())
    }

    @Test
    fun `대소문자·악센트만 다른 주소도 같은 발송 한도를 쓴다`() {
        val base = "renee-${email.substringBefore('@')}@example.com"
        val variants = listOf(base, base.uppercase(), base.replaceFirst("renee", "renée"))

        repeat(PER_HOUR) { assertBody(record(sendCode(variants[it % 2], SIGNUP)), 200, SENT_CODE_BODY) }
        assertBody(record(sendCode(variants[2], SIGNUP)), 200, SENT_CODE_BODY)

        assertThat(recordingEmailSender.sentCodes).hasSize(PER_HOUR)
        assertThat(storedCode(variants[2], SIGNUP)).isNull()
    }

    @Test
    fun `목적이 다르면 한도를 따로 쓴다`() {
        repeat(PER_HOUR) { send() }

        assertBody(record(sendCode(email, PASSWORD_RESET)), 200, SENT_CODE_BODY)

        assertThat(recordingEmailSender.sentCodes.map { it.purpose }).endsWith(PASSWORD_RESET).hasSize(PER_HOUR + 1)
    }

    @Test
    fun `가입된 이메일의 회원가입용 발송은 한도에 걸린 뒤에도 지금처럼 409 EM301이다`() {
        repeat(PER_HOUR) { send() }
        createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

        assertBody(record(sendCode(email, SIGNUP)), 409, errorBody(EMAIL_ALREADY_EXISTS))
    }

    @Test
    fun `가장자리 ① - 제3자가 피해자 주소로 10통을 먼저 보내면 반복하지 않은 피해자의 요청도 같은 200이지만 메일이 없다`() {
        repeat(PER_HOUR) { index -> record(sendCode(email, PASSWORD_RESET, attacker(index))).then().statusCode(200) }

        assertBody(record(sendCode(email, PASSWORD_RESET, VICTIM)), 200, SENT_CODE_BODY)

        assertThat(recordingEmailSender.sentCodes).hasSize(PER_HOUR)
    }

    @Test
    fun `가장자리 ④ - 실제 발송으로 한도를 채운 뒤 메일 서버가 장애여도 초과 요청은 500 EM401이 아니라 200이다`() {
        repeat(PER_HOUR) { send() }
        recordingEmailSender.failNext()

        assertBody(record(sendCode(email, SIGNUP)), 200, SENT_CODE_BODY)

        assertThat(recordingEmailSender.failurePending).isTrue()
        assertThat(recordingEmailSender.sentCodes).hasSize(PER_HOUR)
    }

    @Test
    fun `가장자리 ⑤ - 한도를 넘겨 재발송하면 코드가 만료된 뒤 창이 끝날 때까지 새 코드가 없고 창이 끝나면 다시 받는다`() {
        repeat(PER_HOUR) { send() }
        redisVerificationCodeManager.deleteVerificationCode(email, SIGNUP.name)

        assertBody(record(sendCode(email, SIGNUP)), 200, SENT_CODE_BODY)
        assertThat(storedCode(email, SIGNUP)).isNull()
        record(verifyCode(email, lastSentCode(), SIGNUP)).assertError(VERIFICATION_CODE_EXPIRED)

        endHourWindow()
        send()
        record(verifyCode(email, lastSentCode(), SIGNUP)).then().statusCode(200)
    }

    private fun send(purpose: VerificationPurpose = SIGNUP) {
        assertBody(record(sendCode(email, purpose)), 200, SENT_CODE_BODY)
    }

    private fun lastSentCode(): String = recordingEmailSender.sentCodes.last().code

    private fun codeTtlMillis(): Long =
        redissonClient.getBucket<String>("email:verification:$email:SIGNUP").remainTimeToLive()

    private fun limitKey(kind: String): String = limitKeys().single { it.contains(":$kind:") }

    private fun endHourWindow() {
        assertThat(redissonClient.keys.delete(limitKey("send-hour"))).isEqualTo(1)
    }

    private fun attacker(index: Int): Map<String, String> = mapOf("X-Forwarded-For" to "203.0.113.${index + 1}")

    private companion object {
        const val PER_HOUR = 10
        const val PER_DAY = 20
        val SHORT_TIMEOUT: Duration = Duration.ofMillis(300)
        val VICTIM = mapOf("X-Forwarded-For" to "198.51.100.7")
    }
}
