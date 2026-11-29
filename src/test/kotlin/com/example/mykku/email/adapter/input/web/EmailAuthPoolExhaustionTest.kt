package com.example.mykku.email.adapter.input.web

import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendTemporaryPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.adapter.input.web.EmailAuthApi.verifyCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.wrongCodeFor
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.domain.VerificationPurpose.SIGNUP
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_VERIFICATION_CODE
import com.example.mykku.email.exception.EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("이메일 인증 - DB 커넥션을 얻지 못할 때(풀 고갈) 응답 (BUG-08, D16 가장자리 기록)")
class EmailAuthPoolExhaustionTest : EmailAuthConnectionTestSupport() {

    private val email = uniqueEmail("exhausted")

    @Test
    fun `풀이 고갈되면 SIGNUP send-code는 가입 여부 조회에서 지금처럼 500 C402이고 코드·메일·한도 키를 만들지 않는다`() {
        val response = whileConnectionsExhausted { sendCode(email, SIGNUP) }

        response.assertError(CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(storedCode(email, SIGNUP)).isNull()
        assertThat(recordingEmailSender.sentCodes).isEmpty()
        assertThat(limitKeys()).isEmpty()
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

    private fun verifyWrongRightAndMissing(code: String): Triple<Response, Response, Response> = Triple(
        verifyCode(email, wrongCodeFor(code), SIGNUP),
        verifyCode(email, code, SIGNUP),
        verifyCode(uniqueEmail("exhausted-nobody"), code, SIGNUP)
    )
}
