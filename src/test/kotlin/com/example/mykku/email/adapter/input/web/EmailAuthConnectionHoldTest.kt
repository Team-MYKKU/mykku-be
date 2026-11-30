package com.example.mykku.email.adapter.input.web

import com.example.mykku.email.adapter.input.web.EmailAuthApi.resetPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendTemporaryPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.adapter.input.web.EmailAuthApi.verifyCode
import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.domain.VerificationPurpose.SIGNUP
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_VERIFICATION_CODE
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.CallGate
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@DisplayName("이메일 인증 - SMTP·Redis 응답을 기다리는 동안 DB 커넥션을 쥐지 않는다 (BUG-08)")
class EmailAuthConnectionHoldTest : EmailAuthConnectionTestSupport() {

    private val email = uniqueEmail("hold")

    private val requests: ExecutorService = Executors.newSingleThreadExecutor()

    @AfterEach
    fun stopRequests() {
        requests.shutdownNow()
    }

    @Test
    fun `PASSWORD_RESET send-code는 SMTP 응답을 기다리는 동안 Hikari active 커넥션이 0이고 응답은 그대로 200이다`() {
        val (activeWhileWaiting, response) = activeWhileMailHeld { sendCode(email, PASSWORD_RESET) }

        assertThat(activeWhileWaiting).isZero()
        assertBody(response, 200, SENT_CODE_BODY)
        assertThat(recordingEmailSender.sentCodes.single().code).isEqualTo(storedCode(email, PASSWORD_RESET))
    }

    @Test
    fun `OSIV를 뺀 SIGNUP send-code는 가입 여부 조회 뒤 SMTP 응답을 기다리는 동안 Hikari active 커넥션이 0이고 응답은 그대로 200이다`() {
        val (activeWhileWaiting, response) = activeWhileMailHeld { sendCode(email, SIGNUP) }

        assertThat(activeWhileWaiting).isZero()
        assertBody(response, 200, SENT_CODE_BODY)
        assertThat(recordingEmailSender.sentCodes.single().code).isEqualTo(storedCode(email, SIGNUP))
    }

    @Test
    fun `OSIV를 뺀 임시 비밀번호는 회원 조회 뒤 SMTP 응답을 기다리는 동안 Hikari active 커넥션이 0이고 보낸 값이 저장된다`() {
        val member = createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

        val (activeWhileWaiting, response) = activeWhileMailHeld { sendTemporaryPassword(email) }

        assertThat(activeWhileWaiting).isZero()
        assertBody(response, 200, TEMPORARY_BODY)
        val mailed = recordingEmailSender.sentTemporaryPasswords.single().temporaryPassword
        assertThat(passwordEncoder.matches(mailed, storedPassword(member))).isTrue()
    }

    @ParameterizedTest(name = "verify-code Redis 대기 - {0}")
    @EnumSource(VerificationPurpose::class)
    fun `verify-code는 저장 코드를 Redis에서 읽는 동안 Hikari active 커넥션이 0이고 응답은 그대로 200이다`(
        purpose: VerificationPurpose
    ) {
        sendCode(email, purpose).then().statusCode(200)
        val code = recordingEmailSender.sentCodes.single().code
        val gate = CallGate()

        val (activeWhileWaiting, response) = withCodeStoreReadsHeld(gate) {
            activeWhileHeld(gate) { verifyCode(email, code, purpose) }
        }

        assertThat(activeWhileWaiting).isZero()
        assertBody(response, 200, VERIFIED_BODY)
        assertThat(storedCode(email, purpose)).isNull()
    }

    @Test
    fun `reset-password는 한도용 Redis에 시도를 기록하는 동안 Hikari active 커넥션이 0이고 응답은 그대로 200이다`() {
        val member = resetTarget()
        val gate = CallGate()

        val (activeWhileWaiting, response) = withLimitRedisCallHeld(GET_SCRIPT, 1, gate) {
            activeWhileHeld(gate) { resetPassword(email, RESET_CODE, NEW_PASSWORD) }
        }

        assertThat(activeWhileWaiting).isZero()
        assertBody(response, 200, RESET_BODY)
        assertThat(passwordEncoder.matches(NEW_PASSWORD, storedPassword(member))).isTrue()
    }

    @Test
    fun `reset-password는 틀린 코드의 실패를 한도용 Redis에 기록하는 동안 Hikari active 커넥션이 0이고 응답은 그대로 400 EM102다`() {
        val member = resetTarget()
        val gate = CallGate()

        val (activeWhileWaiting, response) = withLimitRedisCallHeld(GET_SCRIPT, 2, gate) {
            activeWhileHeld(gate) { resetPassword(email, EmailAuthApi.wrongCodeFor(RESET_CODE), NEW_PASSWORD) }
        }

        assertThat(activeWhileWaiting).isZero()
        response.assertError(INVALID_VERIFICATION_CODE)
        assertThat(storedPassword(member)).isEqualTo(member.password)
    }

    @Test
    fun `reset-password는 맞은 코드의 시도 기록을 한도용 Redis에서 지우는 동안 Hikari active 커넥션이 0이고 응답은 그대로 200이다`() {
        resetTarget()
        val gate = CallGate()

        val (activeWhileWaiting, response) = withLimitRedisCallHeld(GET_KEYS, 1, gate) {
            activeWhileHeld(gate) { resetPassword(email, RESET_CODE, NEW_PASSWORD) }
        }

        assertThat(activeWhileWaiting).isZero()
        assertBody(response, 200, RESET_BODY)
        assertThat(storedCode(email, PASSWORD_RESET)).isNull()
    }

    private fun resetTarget(): MemberJpaEntity {
        val member = createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)
        seedCode(email, PASSWORD_RESET, RESET_CODE)
        return member
    }

    private fun activeWhileMailHeld(request: () -> Response): Pair<Int, Response> {
        recordingEmailSender.delayNext(MAIL_HOLD)
        val pending = CompletableFuture.supplyAsync({ request() }, requests)
        await().pollInterval(POLL).atMost(AWAIT_LIMIT).until { recordingEmailSender.delayedSendInProgress }
        val active = activeConnections()
        return active to pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    private fun activeWhileHeld(gate: CallGate, request: () -> Response): Pair<Int, Response> {
        val pending = CompletableFuture.supplyAsync({ request() }, requests)
        gate.awaitArrival()
        val active = activeConnections()
        gate.release()
        return active to pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    private companion object {
        const val RESET_CODE = "482915"
        const val NEW_PASSWORD = "newPassword123!"
        const val TIMEOUT_SECONDS = 20L
        val MAIL_HOLD: Duration = Duration.ofSeconds(1)
        val POLL: Duration = Duration.ofMillis(5)
        val AWAIT_LIMIT: Duration = Duration.ofSeconds(10)
    }
}
