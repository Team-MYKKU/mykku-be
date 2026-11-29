package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.config.RecordingEmailSender.SentCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.resetPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.signup
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.adapter.input.web.EmailAuthApi.verifyCode
import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.domain.VerificationPurpose.SIGNUP
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD
import com.example.mykku.email.exception.EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED
import com.example.mykku.email.tool.RedisVerificationCodeManager
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder

@DisplayName("이메일 인증 코드 흐름 현재 규약 고정 (TEST-030)")
class EmailCodeFlowControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var recordingEmailSender: RecordingEmailSender

    @Autowired
    private lateinit var redisVerificationCodeManager: RedisVerificationCodeManager

    @Autowired
    private lateinit var redissonClient: RedissonClient

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    private val email = uniqueEmail("code-flow")

    @BeforeEach
    fun clearVerificationCodes() {
        redissonClient.keys.deleteByPattern(VERIFICATION_KEYS)
    }

    @Test
    fun `회원가입 흐름 - 메일로 받은 코드로 검증하면 코드가 지워지고 가입 회원은 EMAIL 가입이며 비밀번호 해시가 요청 비밀번호와 맞는다`() {
        val sent = issuedCode(email, SIGNUP)
        assertThat(sent).isEqualTo(SentCode(email, storedCode(email, SIGNUP)!!, SIGNUP))

        verifyCode(email, sent.code, SIGNUP).then().statusCode(200)
        assertThat(storedCode(email, SIGNUP)).isNull()
        signup(email, NEW_PASSWORD).then().statusCode(200)

        val member = memberJpaRepository.findByEmail(email)!!
        assertThat(member.provider).isEqualTo(SocialProvider.EMAIL)
        assertThat(member.socialId).isNull()
        assertThat(passwordEncoder.matches(NEW_PASSWORD, member.password)).isTrue()
    }

    @Test
    fun `비밀번호 재설정 - 받은 코드로 재설정하면 새 비밀번호 로그인은 200, 기존 비밀번호는 401 EM201, 같은 코드 재사용은 400 EM101이다`() {
        saveEmailMember(email, OLD_PASSWORD)
        val code = issuedCode(email, PASSWORD_RESET).code

        resetPassword(email, code, NEW_PASSWORD).then().statusCode(200)

        login(email, NEW_PASSWORD).then().statusCode(200)
        login(email, OLD_PASSWORD).assertError(INVALID_EMAIL_OR_PASSWORD)
        resetPassword(email, code, OTHER_PASSWORD).assertError(VERIFICATION_CODE_EXPIRED)
        login(email, NEW_PASSWORD).then().statusCode(200)
    }

    @Test
    fun `목적 분리 - 회원가입용 코드로 비밀번호를 재설정하면 400 EM101이고 비밀번호와 회원가입용 코드가 그대로다`() {
        val signupCode = issuedCode(email, SIGNUP).code
        val member = saveEmailMember(email, OLD_PASSWORD)

        resetPassword(email, signupCode, NEW_PASSWORD).assertError(VERIFICATION_CODE_EXPIRED)

        assertThat(storedPassword(member)).isEqualTo(member.password)
        assertThat(storedCode(email, SIGNUP)).isEqualTo(signupCode)
        assertThat(storedCode(email, PASSWORD_RESET)).isNull()
    }

    @Test
    fun `목적 분리 - 비밀번호 재설정용 코드로 회원가입 인증을 하면 400 EM101이고 재설정용 코드가 그대로다`() {
        val resetCode = issuedCode(email, PASSWORD_RESET).code

        verifyCode(email, resetCode, SIGNUP).assertError(VERIFICATION_CODE_EXPIRED)

        assertThat(storedCode(email, PASSWORD_RESET)).isEqualTo(resetCode)
    }

    @Test
    fun `인증 코드 검증 API를 PASSWORD_RESET으로 먼저 부르면 코드가 지워져 재설정은 400 EM101이고 비밀번호가 그대로다`() {
        val member = saveEmailMember(email, OLD_PASSWORD)
        val code = issuedCode(email, PASSWORD_RESET).code

        verifyCode(email, code, PASSWORD_RESET).then().statusCode(200)
        resetPassword(email, code, NEW_PASSWORD).assertError(VERIFICATION_CODE_EXPIRED)

        assertThat(storedPassword(member)).isEqualTo(member.password)
        login(email, OLD_PASSWORD).then().statusCode(200)
    }

    @Test
    fun `가입되지 않은 이메일로 재설정하면 401 EM201이고 코드는 이미 지워져 같은 코드로 다시 보내면 400 EM101이다`() {
        val code = issuedCode(email, PASSWORD_RESET).code

        resetPassword(email, code, NEW_PASSWORD).assertError(INVALID_EMAIL_OR_PASSWORD)

        assertThat(storedCode(email, PASSWORD_RESET)).isNull()
        resetPassword(email, code, NEW_PASSWORD).assertError(VERIFICATION_CODE_EXPIRED)
        assertThat(memberJpaRepository.findByEmail(email)).isNull()
    }

    @Test
    fun `비밀번호가 없는 소셜 가입 회원의 이메일 로그인은 어떤 비밀번호여도 401 EM201이다`() {
        val member = createAndSaveMember(memberId = null, email = email, socialId = "flow-social")
        assertThat(member.password).isNull()

        login(email, OLD_PASSWORD).assertError(INVALID_EMAIL_OR_PASSWORD)
        login(email, NEW_PASSWORD).assertError(INVALID_EMAIL_OR_PASSWORD)
    }

    private fun issuedCode(address: String, purpose: VerificationPurpose): SentCode {
        sendCode(address, purpose).then().statusCode(200)
        return recordingEmailSender.sentCodes.last { it.to == address && it.purpose == purpose }
    }

    private fun storedCode(address: String, purpose: VerificationPurpose): String? =
        redisVerificationCodeManager.getVerificationCode(address, purpose.name)

    private fun saveEmailMember(address: String, rawPassword: String): MemberJpaEntity =
        createAndSaveEmailMember(address, passwordEncoder.encode(rawPassword)!!)

    private fun storedPassword(member: MemberJpaEntity): String? =
        memberJpaRepository.findById(member.id).orElseThrow().password

    private companion object {
        const val VERIFICATION_KEYS = "email:verification:*"
        const val OLD_PASSWORD = "oldPassword123!"
        const val NEW_PASSWORD = "newPassword123!"
        const val OTHER_PASSWORD = "otherPassword123!"
    }
}
