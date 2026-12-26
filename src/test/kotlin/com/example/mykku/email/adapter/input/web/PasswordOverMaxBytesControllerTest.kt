package com.example.mykku.email.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.BaseExceptionHandler
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.email.adapter.input.web.EmailAuthApi.resetPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.signup
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD
import com.example.mykku.email.exception.EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED
import com.example.mykku.email.tool.RedisVerificationCodeManager
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder

@DisplayName("72바이트를 넘는 비밀번호 - 가입·재설정·변경은 500 C402 대신 400 C101이고 재설정 코드는 남는다 (BUG-16)")
class PasswordOverMaxBytesControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var recordingEmailSender: RecordingEmailSender

    @Autowired
    private lateinit var redisVerificationCodeManager: RedisVerificationCodeManager

    @Autowired
    private lateinit var redissonClient: RedissonClient

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    private val email = uniqueEmail("max-bytes")

    @BeforeEach
    fun clearVerificationCodes() {
        redissonClient.keys.deleteByPattern(VERIFICATION_KEYS)
    }

    @Test
    fun `가입 - 73자 비밀번호는 400 C101 바이트이고 회원이 만들어지지 않으며 72자는 200이다`() {
        ErrorResponseBytes.assertExact(signup(email, PASSWORD_73), CommonErrorCode.INVALID_INPUT)
        assertThat(memberJpaRepository.findByEmail(email)).isNull()

        signup(email, PASSWORD_72).then().statusCode(200)
        assertThat(passwordEncoder.matches(PASSWORD_72, memberJpaRepository.findByEmail(email)!!.password)).isTrue()
    }

    @Test
    fun `재설정 - 가입 회원의 73자 새 비밀번호는 400 C101 바이트이고 비밀번호와 코드가 그대로라 같은 코드로 72자 재설정은 200이다`() {
        val member = saveEmailMember()
        val code = issuedResetCode()

        ErrorResponseBytes.assertExact(resetPassword(email, code, PASSWORD_73), CommonErrorCode.INVALID_INPUT)
        assertThat(storedCode()).isEqualTo(code)
        assertThat(passwordEncoder.matches(OLD_PASSWORD, storedPassword(member))).isTrue()

        resetPassword(email, code, PASSWORD_72).then().statusCode(200)
        assertThat(storedCode()).isNull()
        assertThat(passwordEncoder.matches(PASSWORD_72, storedPassword(member))).isTrue()
    }

    @Test
    fun `재설정 - 같은 이메일 회원이 여럿이어도 단건처럼 73자는 400 C101이고 코드가 남아 72자 재설정은 EMAIL 회원에 200이다 (BUG-02)`() {
        val member = saveEmailMember()
        val google = createAndSaveMember(memberId = null, email = email, socialId = "google-max-bytes-91")
        val code = issuedResetCode()

        ErrorResponseBytes.assertExact(resetPassword(email, code, PASSWORD_73), CommonErrorCode.INVALID_INPUT)
        assertThat(storedCode()).isEqualTo(code)

        resetPassword(email, code, PASSWORD_72).then().statusCode(200)
        assertThat(storedCode()).isNull()
        assertThat(passwordEncoder.matches(PASSWORD_72, storedPassword(member))).isTrue()
        assertThat(storedPassword(google)).isNull()
    }

    @Test
    fun `재설정 - 대체 주소 회원은 73자여도 지금처럼 401 EM201이고 코드를 폐기해 재시도는 EM101이다`() {
        val placeholder = SocialProvider.KAKAO.placeholderEmail(PLACEHOLDER_SOCIAL_ID)!!
        createAndSaveMember(
            memberId = null, email = placeholder, socialId = PLACEHOLDER_SOCIAL_ID, provider = SocialProvider.KAKAO
        )
        val code = issuedResetCode(placeholder)

        ErrorResponseBytes.assertExact(resetPassword(placeholder, code, PASSWORD_73), INVALID_EMAIL_OR_PASSWORD)

        assertThat(storedCode(placeholder)).isNull()
        resetPassword(placeholder, code, PASSWORD_72).assertError(VERIFICATION_CODE_EXPIRED)
    }

    @Test
    fun `재설정 - 가입하지 않은 이메일은 73자여도 401 EM201이고 코드를 폐기해 재시도는 EM101이다`() {
        val code = issuedResetCode()

        ErrorResponseBytes.assertExact(resetPassword(email, code, PASSWORD_73), INVALID_EMAIL_OR_PASSWORD)

        assertThat(storedCode()).isNull()
        resetPassword(email, code, PASSWORD_72).assertError(VERIFICATION_CODE_EXPIRED)
    }

    @Test
    fun `재설정 코드 조건부 폐기 - 검증한 코드와 같을 때만 지우고 새로 발급된 코드는 남긴다`() {
        val replaced = redisVerificationCodeManager.saveVerificationCode(email, PASSWORD_RESET.name)

        val deleted = redisVerificationCodeManager.deleteVerificationCodeIfMatches(email, PASSWORD_RESET.name, "000000x")

        assertThat(deleted).isFalse()
        assertThat(storedCode()).isEqualTo(replaced)
        assertThat(redisVerificationCodeManager.deleteVerificationCodeIfMatches(email, PASSWORD_RESET.name, replaced))
            .isTrue()
        assertThat(storedCode()).isNull()
    }

    @Test
    fun `가입 - 73자 비밀번호 거절은 이유만 담은 WARN 한 줄이고 비밀번호와 이메일을 로그에 남기지 않는다`() {
        val messages = LogCapture(BaseExceptionHandler::class.java).use { logs ->
            ErrorResponseBytes.assertExact(signup(email, PASSWORD_73), CommonErrorCode.INVALID_INPUT)
            listOf(Level.ERROR, Level.WARN, Level.INFO).flatMap { logs.messages(it) }
        }

        assertThat(messages).containsExactly("CommonException[C101]: 비밀번호가 72바이트를 넘습니다")
        assertThat(messages).noneMatch { it.contains(PASSWORD_73) || it.contains(email) }
    }

    @Test
    fun `변경 - 73자 새 비밀번호는 400 C101 바이트이고 비밀번호가 그대로이며 72자는 200이다`() {
        val member = saveEmailMember()

        ErrorResponseBytes.assertExact(changePassword(member, OLD_PASSWORD, PASSWORD_73), CommonErrorCode.INVALID_INPUT)
        assertThat(passwordEncoder.matches(OLD_PASSWORD, storedPassword(member))).isTrue()

        changePassword(member, OLD_PASSWORD, PASSWORD_72).then().statusCode(200)
        assertThat(passwordEncoder.matches(PASSWORD_72, storedPassword(member))).isTrue()
    }

    @Test
    fun `변경 - 현재 비밀번호가 틀리면 73자 새 비밀번호여도 지금처럼 400 MB103이 먼저다`() {
        val member = saveEmailMember()

        val response = changePassword(member, "wrongPassword123!", PASSWORD_73)

        ErrorResponseBytes.assertExact(response, MemberErrorCode.INVALID_CURRENT_PASSWORD)
        assertThat(passwordEncoder.matches(OLD_PASSWORD, storedPassword(member))).isTrue()
    }

    private fun saveEmailMember(): MemberJpaEntity =
        createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

    private fun issuedResetCode(address: String = email): String {
        sendCode(address, PASSWORD_RESET).then().statusCode(200)
        return recordingEmailSender.sentCodes.last { it.to == address && it.purpose == PASSWORD_RESET }.code
    }

    private fun changePassword(member: MemberJpaEntity, currentPassword: String, newPassword: String): Response =
        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .contentType(ContentType.JSON)
            .body(mapOf("currentPassword" to currentPassword, "newPassword" to newPassword))
            .`when`()
            .put("/api/v1/members/password")

    private fun storedCode(address: String = email): String? =
        redisVerificationCodeManager.getVerificationCode(address, PASSWORD_RESET.name)

    private fun storedPassword(member: MemberJpaEntity): String? =
        memberJpaRepository.findById(member.id).orElseThrow().password

    private companion object {
        const val VERIFICATION_KEYS = "email:verification:*"
        const val OLD_PASSWORD = "oldPassword123!"
        const val PLACEHOLDER_SOCIAL_ID = "9016"
        val PASSWORD_72 = "Aa1!" + "a".repeat(68)
        val PASSWORD_73 = "Aa1!" + "a".repeat(69)
    }
}
