package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.resetPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendTemporaryPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.signup
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.domain.VerificationPurpose.SIGNUP
import com.example.mykku.email.exception.EmailAuthErrorCode.EMAIL_ALREADY_EXISTS
import com.example.mykku.email.exception.EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED
import com.example.mykku.email.tool.RedisVerificationCodeManager
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("현재 동작 - 같은 이메일 회원이 여럿이면 이메일 로그인·재설정·임시 비밀번호는 500 C402이고 재설정은 코드를 폐기하며 회원 행은 그대로다 (BUG-02)")
class DuplicateEmailMemberControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var recordingEmailSender: RecordingEmailSender

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    @Autowired
    private lateinit var redisVerificationCodeManager: RedisVerificationCodeManager

    private val email = uniqueEmail("duplicate-email")

    @Test
    fun `EMAIL 회원과 같은 이메일의 GOOGLE 회원이 있으면 이메일 로그인은 맞는 비밀번호여도 500 C402 바이트이고 행이 그대로다`() {
        val rows = saveEmailAndGoogleMembers(email, email)

        assertServerErrorBytes(login(email, PASSWORD))

        assertThat(memberRows()).isEqualTo(rows)
    }

    @Test
    fun `재설정은 받은 정답 코드여도 500 C402 바이트이고 코드를 먼저 폐기해 같은 코드 재시도는 400 EM101이며 비밀번호가 그대로다`() {
        val rows = saveEmailAndGoogleMembers(email, email)
        val code = issuedResetCode()

        assertServerErrorBytes(resetPassword(email, code, NEW_PASSWORD))

        assertThat(redisVerificationCodeManager.getVerificationCode(email, PASSWORD_RESET.name)).isNull()
        resetPassword(email, code, NEW_PASSWORD).assertError(VERIFICATION_CODE_EXPIRED)
        assertThat(memberRows()).isEqualTo(rows)
    }

    @Test
    fun `임시 비밀번호 발송은 500 C402 바이트이고 메일을 보내지 않으며 두 회원의 비밀번호가 그대로다`() {
        val rows = saveEmailAndGoogleMembers(email, email)

        assertServerErrorBytes(sendTemporaryPassword(email))

        assertThat(recordingEmailSender.sentTemporaryPasswords).isEmpty()
        assertThat(memberRows()).isEqualTo(rows)
    }

    @Test
    fun `대소문자만 다른 이메일의 두 회원도 같은 이메일 다건이라 어느 표기로 요청해도 로그인과 임시 비밀번호가 500 C402다`() {
        val upperCase = email.uppercase()
        val rows = saveEmailAndGoogleMembers(email, upperCase)

        listOf(login(upperCase, PASSWORD), login(email, PASSWORD), sendTemporaryPassword(upperCase))
            .forEach { assertServerErrorBytes(it) }

        assertThat(recordingEmailSender.sentTemporaryPasswords).isEmpty()
        assertThat(memberRows()).isEqualTo(rows)
    }

    @Test
    fun `존재만 보는 가입 확인은 다건이어도 지금처럼 가입용 코드 발송과 가입이 409 EM301이고 재설정용 코드 발송은 200이다`() {
        val rows = saveEmailAndGoogleMembers(email, email)

        sendCode(email, SIGNUP).assertError(EMAIL_ALREADY_EXISTS)
        signup(email, NEW_PASSWORD).assertError(EMAIL_ALREADY_EXISTS)
        sendCode(email, PASSWORD_RESET).then().statusCode(200)

        assertThat(recordingEmailSender.sentCodes.map { it.to to it.purpose }).containsExactly(email to PASSWORD_RESET)
        assertThat(memberRows()).isEqualTo(rows)
    }

    private fun saveEmailAndGoogleMembers(emailMemberEmail: String, googleMemberEmail: String): List<List<Any?>> {
        createAndSaveEmailMember(uniqueEmail("duplicate-decoy"), passwordEncoder.encode(PASSWORD)!!)
        createAndSaveEmailMember(emailMemberEmail, passwordEncoder.encode(PASSWORD)!!)
        createAndSaveMember(memberId = null, email = googleMemberEmail, socialId = "google-duplicate-email-91")
        return memberRows()
    }

    private fun issuedResetCode(): String {
        sendCode(email, PASSWORD_RESET).then().statusCode(200)
        return recordingEmailSender.sentCodes.single { it.to == email && it.purpose == PASSWORD_RESET }.code
    }

    private fun memberRows(): List<List<Any?>> = memberJpaRepository.findAll().sortedBy { it.id }.map {
        listOf(it.id, it.provider, it.socialId, it.email, it.password, it.memberId, it.nickname, it.updatedAt)
    }

    private fun assertServerErrorBytes(response: Response) {
        val error = CommonErrorCode.INTERNAL_SERVER_ERROR
        assertThat(response.statusCode).isEqualTo(error.status.value())
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8))
            .isEqualTo("""{"code":"${error.code}","message":"${error.message}"}""")
    }

    companion object {
        private const val PASSWORD = "password123!"
        private const val NEW_PASSWORD = "newPassword123!"
    }
}
