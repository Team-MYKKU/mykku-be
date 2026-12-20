package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.email.adapter.input.web.EmailAuthApi.resetPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.signup
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.adapter.input.web.EmailAuthApi.wrongCodeFor
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.exception.EmailAuthErrorCode.EMAIL_ALREADY_EXISTS
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_VERIFICATION_CODE
import com.example.mykku.email.exception.EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED
import com.example.mykku.email.tool.RedisVerificationCodeManager
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder

@DisplayName("현재 동작 - 72바이트를 넘는 비밀번호도 가입 EM301·재설정 EM101·EM102·EM201 검사가 먼저 실패하면 400 C101이 아니라 그 에러다 (BUG-16)")
class PasswordOverLimitPrecedenceCurrentBehaviorControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var recordingEmailSender: RecordingEmailSender

    @Autowired
    private lateinit var redisVerificationCodeManager: RedisVerificationCodeManager

    @Autowired
    private lateinit var redissonClient: RedissonClient

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    private val email = uniqueEmail("over-limit")

    @BeforeEach
    fun clearVerificationCodes() {
        redissonClient.keys.deleteByPattern(VERIFICATION_KEYS)
    }

    @Test
    fun `현재 동작 - 이미 가입된 이메일로 73자 비밀번호 가입을 보내면 409 EM301이고 회원 행과 비밀번호가 그대로다`() {
        val member = saveEmailMember()

        signup(email, PASSWORD_73).assertError(EMAIL_ALREADY_EXISTS)

        assertThat(memberJpaRepository.count()).isEqualTo(1)
        assertThat(storedPassword(member)).isEqualTo(member.password)
    }

    @Test
    fun `현재 동작 - 재설정 코드 없이 73자 새 비밀번호를 보내면 400 EM101이고 비밀번호가 그대로다`() {
        val member = saveEmailMember()

        resetPassword(email, "123456", PASSWORD_73).assertError(VERIFICATION_CODE_EXPIRED)

        assertThat(storedPassword(member)).isEqualTo(member.password)
    }

    @Test
    fun `현재 동작 - 틀린 재설정 코드와 73자 새 비밀번호를 보내면 400 EM102이고 코드와 비밀번호가 그대로다`() {
        val member = saveEmailMember()
        val code = issuedResetCode()

        resetPassword(email, wrongCodeFor(code), PASSWORD_73).assertError(INVALID_VERIFICATION_CODE)

        assertThat(storedCode()).isEqualTo(code)
        assertThat(storedPassword(member)).isEqualTo(member.password)
    }

    @Test
    fun `현재 동작 - 가입되지 않은 이메일에 맞는 코드와 73자 새 비밀번호를 보내면 401 EM201이고 코드는 이미 지워져 재시도는 EM101이다`() {
        val code = issuedResetCode()

        resetPassword(email, code, PASSWORD_73).assertError(INVALID_EMAIL_OR_PASSWORD)

        assertThat(storedCode()).isNull()
        resetPassword(email, code, PASSWORD_73).assertError(VERIFICATION_CODE_EXPIRED)
        assertThat(memberJpaRepository.findByEmail(email)).isNull()
    }

    private fun saveEmailMember(): MemberJpaEntity =
        createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

    private fun issuedResetCode(): String {
        sendCode(email, PASSWORD_RESET).then().statusCode(200)
        return recordingEmailSender.sentCodes.last { it.to == email && it.purpose == PASSWORD_RESET }.code
    }

    private fun storedCode(): String? = redisVerificationCodeManager.getVerificationCode(email, PASSWORD_RESET.name)

    private fun storedPassword(member: MemberJpaEntity): String? =
        memberJpaRepository.findById(member.id).orElseThrow().password

    private companion object {
        const val VERIFICATION_KEYS = "email:verification:*"
        const val OLD_PASSWORD = "oldPassword123!"
        val PASSWORD_73 = "Aa1!" + "a".repeat(69)
    }
}
