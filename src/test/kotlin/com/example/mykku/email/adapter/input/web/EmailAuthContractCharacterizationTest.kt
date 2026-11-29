package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.exception.EmailAuthErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInfo
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.redisson.api.RBucket
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder
import java.time.Duration

class EmailAuthContractCharacterizationTest : BaseControllerTest() {

    @Autowired
    private lateinit var redissonClient: RedissonClient

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    @Autowired
    private lateinit var tokenProvider: TokenProvider

    private lateinit var email: String

    private lateinit var otherEmail: String

    @BeforeEach
    fun assignOwnEmails(testInfo: TestInfo) {
        val token = Integer.toHexString((testInfo.testMethod.orElseThrow().name + testInfo.displayName).hashCode())
        email = "email-auth-$token@example.com"
        otherEmail = "email-auth-$token-other@example.com"
        deleteOwnVerificationKeys()
    }

    @AfterEach
    fun clearOwnVerificationKeys() {
        deleteOwnVerificationKeys()
    }

    @Test
    fun `회원가입용 코드 발송 - 가입된 이메일이면 409 EM301이고 코드를 저장하지 않으며 가입되지 않은 이메일은 발송된다`() {
        saveEmailMember(email, OLD_PASSWORD)

        sendCode(email, VerificationPurpose.SIGNUP).assertError(409, EmailAuthErrorCode.EMAIL_ALREADY_EXISTS)

        assertThat(bucket(email, VerificationPurpose.SIGNUP).isExists).isFalse()
        issueCode(otherEmail, VerificationPurpose.SIGNUP)
    }

    @Test
    fun `회원가입 - 가입된 이메일이면 409 EM301이고 회원 행과 비밀번호가 그대로다`() {
        val existing = saveEmailMember(email, OLD_PASSWORD)

        signup(email, NEW_PASSWORD).assertError(409, EmailAuthErrorCode.EMAIL_ALREADY_EXISTS)

        assertThat(memberJpaRepository.findAll().map { it.id }).containsExactly(existing.id)
        assertThat(storedPassword(existing)).isEqualTo(existing.password)
    }

    @Test
    fun `회원가입 - 비밀번호 형식이 틀리면 400 C101이고 회원을 만들지 않는다`() {
        signup(email, "short")
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))

        assertThat(memberJpaRepository.findByEmail(email)).isNull()
    }

    @Test
    fun `코드 검증 - 틀린 코드면 400 EM102이고 저장된 코드가 그대로다`() {
        val code = issueCode(email, VerificationPurpose.SIGNUP)

        verifyCode(email, wrongCodeFor(code), VerificationPurpose.SIGNUP)
            .assertError(400, EmailAuthErrorCode.INVALID_VERIFICATION_CODE)

        assertThat(bucket(email, VerificationPurpose.SIGNUP).get()).isEqualTo(code)
    }

    @Test
    fun `코드 검증 - 발급 이력이 없는 코드면 다른 이메일에 발급된 코드여도 400 EM101이다`() {
        val otherCode = issueCode(otherEmail, VerificationPurpose.SIGNUP)

        verifyCode(email, otherCode, VerificationPurpose.SIGNUP)
            .assertError(400, EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED)

        assertThat(bucket(email, VerificationPurpose.SIGNUP).isExists).isFalse()
        assertThat(bucket(otherEmail, VerificationPurpose.SIGNUP).get()).isEqualTo(otherCode)
    }

    @Test
    fun `비밀번호 재설정 - 받은 정답 코드면 200이고 그 회원 비밀번호만 바뀌며 코드가 지워진다`() {
        val member = saveEmailMember(email, OLD_PASSWORD)
        val other = saveEmailMember(otherEmail, OLD_PASSWORD)
        val code = issueCode(email, VerificationPurpose.PASSWORD_RESET)

        resetPassword(email, code, NEW_PASSWORD).statusCode(200)

        assertThat(passwordEncoder.matches(NEW_PASSWORD, storedPassword(member))).isTrue()
        assertThat(storedPassword(other)).isEqualTo(other.password)
        assertThat(bucket(email, VerificationPurpose.PASSWORD_RESET).isExists).isFalse()
    }

    @Test
    fun `비밀번호 재설정 - 틀린 코드면 400 EM102이고 비밀번호와 저장된 코드가 그대로다`() {
        val member = saveEmailMember(email, OLD_PASSWORD)
        val code = issueCode(email, VerificationPurpose.PASSWORD_RESET)

        resetPassword(email, wrongCodeFor(code), NEW_PASSWORD)
            .assertError(400, EmailAuthErrorCode.INVALID_VERIFICATION_CODE)

        assertThat(storedPassword(member)).isEqualTo(member.password)
        assertThat(bucket(email, VerificationPurpose.PASSWORD_RESET).get()).isEqualTo(code)
    }

    @Test
    fun `비밀번호 재설정 - 발급 이력이 없는 코드면 다른 이메일에 발급된 코드여도 400 EM101이고 비밀번호가 그대로다`() {
        val member = saveEmailMember(email, OLD_PASSWORD)
        val other = saveEmailMember(otherEmail, OLD_PASSWORD)
        val otherCode = issueCode(otherEmail, VerificationPurpose.PASSWORD_RESET)

        resetPassword(email, otherCode, NEW_PASSWORD)
            .assertError(400, EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED)

        assertThat(storedPassword(member)).isEqualTo(member.password)
        assertThat(storedPassword(other)).isEqualTo(other.password)
        assertThat(bucket(otherEmail, VerificationPurpose.PASSWORD_RESET).get()).isEqualTo(otherCode)
    }

    @Test
    fun `이메일 로그인 - 맞는 비밀번호면 200이고 그 회원의 토큰을 isExistingUser=true로 준다`() {
        val member = saveEmailMember(email, OLD_PASSWORD)
        saveEmailMember(otherEmail, OLD_PASSWORD)

        val accessToken = login(email, OLD_PASSWORD)
            .statusCode(200)
            .body("data.isExistingUser", equalTo(true))
            .extract().path<String>("data.accessToken")

        assertThat(tokenProvider.getMemberIdFromToken(accessToken)).isEqualTo(member.id)
    }

    @Test
    fun `이메일 로그인 - 가입되지 않은 이메일이면 다른 회원의 비밀번호여도 401 EM201이다`() {
        saveEmailMember(otherEmail, OLD_PASSWORD)

        login(email, OLD_PASSWORD).assertError(401, EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD)
    }

    @Test
    fun `이메일 로그인 - 틀린 비밀번호면 다른 회원의 비밀번호여도 401 EM201이다`() {
        saveEmailMember(email, OLD_PASSWORD)
        saveEmailMember(otherEmail, NEW_PASSWORD)

        login(email, NEW_PASSWORD).assertError(401, EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD)
    }

    @ParameterizedTest(name = "발송 TTL - {0}")
    @EnumSource(VerificationPurpose::class)
    fun `코드를 발송하면 그 이메일·목적 키에 3분 TTL로 저장된다`(purpose: VerificationPurpose) {
        issueCode(email, purpose)

        assertFreshTtl(email, purpose)
    }

    @ParameterizedTest(name = "재발송 - {0}")
    @EnumSource(VerificationPurpose::class)
    fun `같은 이메일·목적으로 다시 발송하면 새 코드로 바뀌고 TTL이 3분으로 다시 시작되며 이전 코드는 400 EM102다`(
        purpose: VerificationPurpose
    ) {
        val firstCode = issueCode(email, purpose)
        assertThat(bucket(email, purpose).expire(SHORTENED_TTL)).isTrue()
        assertThat(bucket(email, purpose).remainTimeToLive()).isLessThanOrEqualTo(SHORTENED_TTL.toMillis())

        val resentCode = issueCode(email, purpose)
        assertFreshTtl(email, purpose)
        val secondCode = resendUntilDifferentFrom(firstCode, resentCode, email, purpose)

        assertFreshTtl(email, purpose)
        assertThat(secondCode).isNotEqualTo(firstCode)
        verifyCode(email, firstCode, purpose).assertError(400, EmailAuthErrorCode.INVALID_VERIFICATION_CODE)
        assertThat(bucket(email, purpose).get()).isEqualTo(secondCode)
    }

    @Test
    fun `코드 검증 - 받은 정답 코드면 200이고 코드를 바로 지워 같은 코드로 다시 검증하면 400 EM101이다`() {
        val code = issueCode(email, VerificationPurpose.SIGNUP)

        verifyCode(email, code, VerificationPurpose.SIGNUP).statusCode(200)

        assertThat(bucket(email, VerificationPurpose.SIGNUP).isExists).isFalse()
        verifyCode(email, code, VerificationPurpose.SIGNUP)
            .assertError(400, EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED)
    }

    @Test
    fun `회원가입용 코드가 만료되면 받은 정답 코드로 검증해도 400 EM101이다`() {
        val code = issueCode(email, VerificationPurpose.SIGNUP)

        expireCode(email, VerificationPurpose.SIGNUP)

        verifyCode(email, code, VerificationPurpose.SIGNUP)
            .assertError(400, EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED)
    }

    @Test
    fun `비밀번호 재설정용 코드가 만료되면 받은 정답 코드로 재설정해도 400 EM101이고 비밀번호가 그대로다`() {
        val member = saveEmailMember(email, OLD_PASSWORD)
        val code = issueCode(email, VerificationPurpose.PASSWORD_RESET)

        expireCode(email, VerificationPurpose.PASSWORD_RESET)

        resetPassword(email, code, NEW_PASSWORD)
            .assertError(400, EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED)
        assertThat(storedPassword(member)).isEqualTo(member.password)
    }

    private fun deleteOwnVerificationKeys() {
        listOf(email, otherEmail).forEach { address ->
            VerificationPurpose.entries.forEach { bucket(address, it).delete() }
        }
    }

    private fun saveEmailMember(address: String, rawPassword: String): MemberJpaEntity =
        createAndSaveEmailMember(address, passwordEncoder.encode(rawPassword)!!)

    private fun storedPassword(member: MemberJpaEntity): String? =
        memberJpaRepository.findById(member.id).orElseThrow().password

    private fun bucket(address: String, purpose: VerificationPurpose): RBucket<String> =
        redissonClient.getBucket("$VERIFICATION_KEY_PREFIX$address:${purpose.name}")

    private fun issueCode(address: String, purpose: VerificationPurpose): String {
        sendCode(address, purpose).statusCode(200)
        val code = bucket(address, purpose).get()
        assertThat(code).matches("[0-9]{6}")
        return code
    }

    private fun resendUntilDifferentFrom(
        firstCode: String,
        resentCode: String,
        address: String,
        purpose: VerificationPurpose
    ): String {
        var code = resentCode
        repeat(MAX_EXTRA_RESENDS) {
            if (code != firstCode) return code
            code = issueCode(address, purpose)
        }
        return code
    }

    private fun wrongCodeFor(code: String): String = ((code.toInt() + 1) % 1_000_000).toString().padStart(6, '0')

    private fun assertFreshTtl(address: String, purpose: VerificationPurpose) {
        assertThat(bucket(address, purpose).remainTimeToLive())
            .isGreaterThan(CODE_TTL.minus(TTL_SLACK).toMillis())
            .isLessThanOrEqualTo(CODE_TTL.toMillis())
    }

    private fun expireCode(address: String, purpose: VerificationPurpose) {
        val bucket = bucket(address, purpose)
        assertThat(bucket.expire(EXPIRING_TTL)).isTrue()
        await().atMost(EXPIRY_WAIT).pollInterval(EXPIRY_POLL).until { !bucket.isExists }
    }

    private fun sendCode(address: String, purpose: VerificationPurpose): ValidatableResponse =
        post("send-code", mapOf("email" to address, "purpose" to purpose.name))

    private fun verifyCode(address: String, code: String, purpose: VerificationPurpose): ValidatableResponse =
        post("verify-code", mapOf("email" to address, "code" to code, "purpose" to purpose.name))

    private fun signup(address: String, password: String): ValidatableResponse =
        post("signup", mapOf("email" to address, "password" to password))

    private fun login(address: String, password: String): ValidatableResponse =
        post("login", mapOf("email" to address, "password" to password))

    private fun resetPassword(address: String, code: String, newPassword: String): ValidatableResponse =
        post("reset-password", mapOf("email" to address, "code" to code, "newPassword" to newPassword))

    private fun post(path: String, body: Map<String, String>): ValidatableResponse =
        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(body)
            .`when`()
            .post("$BASE_PATH/$path")
            .then()

    private fun ValidatableResponse.assertError(status: Int, errorCode: DomainErrorCode): ValidatableResponse =
        statusCode(status)
            .body("code", equalTo(errorCode.code))
            .body("message", equalTo(errorCode.message))

    companion object {
        private const val BASE_PATH = "/api/v1/email-auth"
        private const val VERIFICATION_KEY_PREFIX = "email:verification:"
        private const val OLD_PASSWORD = "oldPassword123!"
        private const val NEW_PASSWORD = "newPassword123!"
        private const val MAX_EXTRA_RESENDS = 5
        private val CODE_TTL: Duration = Duration.ofMinutes(3)
        private val TTL_SLACK: Duration = Duration.ofSeconds(10)
        private val SHORTENED_TTL: Duration = Duration.ofSeconds(30)
        private val EXPIRING_TTL: Duration = Duration.ofMillis(300)
        private val EXPIRY_WAIT: Duration = Duration.ofSeconds(5)
        private val EXPIRY_POLL: Duration = Duration.ofMillis(50)
    }
}
