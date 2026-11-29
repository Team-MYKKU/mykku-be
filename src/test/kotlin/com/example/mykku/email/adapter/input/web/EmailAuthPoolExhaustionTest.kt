package com.example.mykku.email.adapter.input.web

import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.resetPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendTemporaryPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.adapter.input.web.EmailAuthApi.verifyCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.wrongCodeFor
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.domain.VerificationPurpose.SIGNUP
import com.example.mykku.email.exception.EmailAuthErrorCode.EMAIL_SEND_FAILED
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_VERIFICATION_CODE
import com.example.mykku.email.exception.EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED
import com.example.mykku.util.CallGate
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@DisplayName("이메일 인증 - DB 커넥션을 얻지 못할 때(풀 고갈) 응답 (BUG-08, D16 가장자리 기록)")
class EmailAuthPoolExhaustionTest : EmailAuthConnectionTestSupport() {

    private val email = uniqueEmail("exhausted")

    private val requests: ExecutorService = Executors.newSingleThreadExecutor()

    @AfterEach
    fun stopRequests() {
        requests.shutdownNow()
    }

    @Test
    fun `풀이 고갈되면 SIGNUP send-code는 가입 여부 조회에서 지금처럼 500 C402이고 코드·메일·한도 키를 만들지 않는다`() {
        val response = whileConnectionsExhausted { sendCode(email, SIGNUP) }

        response.assertError(CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(storedCode(email, SIGNUP)).isNull()
        assertThat(recordingEmailSender.sentCodes).isEmpty()
        assertThat(limitKeys()).isEmpty()
    }

    @ParameterizedTest(name = "코드 {0}")
    @ValueSource(strings = [RESET_CODE, WRONG_RESET_CODE])
    fun `풀이 고갈되면 reset-password는 코드가 맞든 틀리든 지금처럼 500 C402이고 저장 코드와 비밀번호가 그대로다`(code: String) {
        val member = createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)
        seedCode(email, PASSWORD_RESET, RESET_CODE)

        val response = whileConnectionsExhausted { resetPassword(email, code, NEW_PASSWORD) }

        response.assertError(CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(storedCode(email, PASSWORD_RESET)).isEqualTo(RESET_CODE)
        assertThat(storedPassword(member)).isEqualTo(member.password)
    }

    @Test
    fun `풀이 고갈되면 임시 비밀번호는 회원 조회에서 지금처럼 500 C402이고 메일·한도 예약 없이 비밀번호가 그대로다`() {
        val member = createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

        val response = whileConnectionsExhausted { sendTemporaryPassword(email) }

        response.assertError(CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(recordingEmailSender.sentTemporaryPasswords).isEmpty()
        assertThat(limitKeys()).isEmpty()
        assertThat(storedPassword(member)).isEqualTo(member.password)
    }

    @Test
    fun `바뀐 뒤 동작(D16) - 풀이 고갈돼도 PASSWORD_RESET send-code는 DB 없이 끝나 정상 때와 같은 200이고 저장한 코드를 메일로 보낸다`() {
        val response = whileConnectionsExhausted { sendCode(email, PASSWORD_RESET) }

        assertBody(response, 200, SENT_CODE_BODY)
        assertThat(recordingEmailSender.sentCodes.single().code).isEqualTo(storedCode(email, PASSWORD_RESET))
    }

    @Test
    fun `바뀐 뒤 동작(D16) - 풀이 고갈돼도 verify-code는 Redis 결과대로 틀린 코드 400 EM102·맞는 코드 200·없는 코드 400 EM101이다`() {
        sendCode(email, SIGNUP).then().statusCode(200)
        val code = recordingEmailSender.sentCodes.single().code

        val (wrong, right, missing) = whileConnectionsExhausted { verifyWrongRightAndMissing(code) }

        wrong.assertError(INVALID_VERIFICATION_CODE)
        assertBody(right, 200, VERIFIED_BODY)
        missing.assertError(VERIFICATION_CODE_EXPIRED)
        assertThat(storedCode(email, SIGNUP)).isNull()
    }

    @Test
    fun `바뀐 뒤 동작(D16) - 풀이 고갈돼도 PASSWORD_RESET send-code 메일이 실패하면 정상 때와 같은 500 EM401이고 저장 코드는 이미 새 값이다`() {
        seedCode(email, PASSWORD_RESET, PREVIOUS_CODE)
        recordingEmailSender.failNext()

        val response = whileConnectionsExhausted { sendCode(email, PASSWORD_RESET) }

        response.assertError(EMAIL_SEND_FAILED)
        assertThat(storedCode(email, PASSWORD_RESET)).isNotEqualTo(PREVIOUS_CODE).matches(SIX_DIGITS)
        assertThat(recordingEmailSender.sentCodes).isEmpty()
        assertThat(limitKeys()).isEmpty()
    }

    @Test
    fun `바뀐 뒤 동작(D16) - 풀이 고갈에 코드 저장 Redis 실패가 겹치면 PASSWORD_RESET send-code·verify-code는 정상 때와 같은 500 C401이다`() {
        val (send, verify) = withCodeStoreUnavailable {
            whileConnectionsExhausted { sendCode(email, PASSWORD_RESET) to verifyCode(email, ANY_CODE, SIGNUP) }
        }

        send.assertError(CommonErrorCode.REDIS_CONNECTION_FAILURE)
        verify.assertError(CommonErrorCode.REDIS_CONNECTION_FAILURE)
        assertThat(recordingEmailSender.sentCodes).isEmpty()
        assertThat(limitKeys()).isEmpty()
    }

    @Test
    fun `바뀐 뒤 동작(D16) - 임시 비밀번호 메일을 보내는 동안 나머지 풀이 고갈되면 발송 뒤 저장에서 500 C402이고 메일은 나갔지만 비밀번호는 그대로이며 예약을 되돌린다`() {
        val member = createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

        val response = sendTemporaryPasswordWhilePoolRunsOutDuringMail()

        response.assertError(CommonErrorCode.INTERNAL_SERVER_ERROR)
        val mailed = recordingEmailSender.sentTemporaryPasswords.single().temporaryPassword
        assertThat(storedPassword(member)).isEqualTo(member.password)
        login(email, mailed).assertError(INVALID_EMAIL_OR_PASSWORD)
        assertThat(limitKeys()).isEmpty()
    }

    private fun verifyWrongRightAndMissing(code: String): Triple<Response, Response, Response> = Triple(
        verifyCode(email, wrongCodeFor(code), SIGNUP),
        verifyCode(email, code, SIGNUP),
        verifyCode(uniqueEmail("exhausted-nobody"), code, SIGNUP)
    )

    private fun sendTemporaryPasswordWhilePoolRunsOutDuringMail(): Response {
        val gate = CallGate()
        return withTemporaryPasswordMailHeld(gate) {
            val pending = CompletableFuture.supplyAsync({ sendTemporaryPassword(email) }, requests)
            gate.awaitArrival()
            whileRemainingConnectionsExhausted { releaseAndAwait(gate, pending) }
        }
    }

    private fun releaseAndAwait(gate: CallGate, pending: CompletableFuture<Response>): Response {
        gate.release()
        return pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    private companion object {
        const val PREVIOUS_CODE = "previous"
        const val SIX_DIGITS = "\\d{6}"
        const val ANY_CODE = "123456"
        const val RESET_CODE = "482915"
        const val WRONG_RESET_CODE = "482916"
        const val NEW_PASSWORD = "newPassword123!"
        const val TIMEOUT_SECONDS = 20L
    }
}
