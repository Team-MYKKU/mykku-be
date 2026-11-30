package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.resetPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendTemporaryPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.adapter.input.web.EmailAuthApi.verifyCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.wrongCodeFor
import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.domain.VerificationPurpose.SIGNUP
import com.example.mykku.email.exception.EmailAuthErrorCode
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_VERIFICATION_CODE
import com.example.mykku.email.tool.RedisVerificationCodeManager
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("이메일 인증 반복 요청 현재 규약 고정 - 한도 강제가 꺼진 기본값에서 응답·발송이 지금과 같다 (P07)")
class EmailAuthRepeatedRequestControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var recordingEmailSender: RecordingEmailSender

    @Autowired
    private lateinit var redisVerificationCodeManager: RedisVerificationCodeManager

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    private val email = uniqueEmail("repeat")

    private val responses = mutableListOf<Response>()

    @AfterEach
    fun onlyExistingCodesAndNo429() {
        assertThat(responses.map { it.statusCode }).doesNotContain(TOO_MANY_REQUESTS)
        assertThat(responses.mapNotNull { it.path<String?>("code") }).isSubsetOf(EXISTING_CODES)
        VerificationPurpose.entries.forEach { redisVerificationCodeManager.deleteVerificationCode(email, it.name) }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(VerificationPurpose::class)
    fun `같은 주소로 25번 재발송하면 매번 같은 200 본문이고 25통이 모두 나가며 마지막으로 보낸 코드만 통한다`(
        purpose: VerificationPurpose
    ) {
        repeat(REPEATS) { assertSameBody(record(sendCode(email, purpose)), 200, SENT_CODE_BODY) }

        val sent = recordingEmailSender.sentCodes
        assertThat(sent).hasSize(REPEATS).allMatch { it.to == email && it.purpose == purpose }
        assertThat(storedCode(purpose)).isEqualTo(sent.last().code)
        assertSameBody(record(verifyCode(email, sent.last().code, purpose)), 200, VERIFIED_BODY)
    }

    @Test
    fun `인증 코드 검증 - 25번 틀리면 매번 같은 400 EM102 본문이고 코드가 그대로이며 그 뒤 정답은 200이다`() {
        val code = sentCode(SIGNUP)

        (1..REPEATS).forEach { offset ->
            assertSameBody(record(verifyCode(email, wrongCodeFor(code, offset), SIGNUP)), 400, errorBody(INVALID))
            assertThat(storedCode(SIGNUP)).isEqualTo(code)
        }

        assertSameBody(record(verifyCode(email, code, SIGNUP)), 200, VERIFIED_BODY)
        assertThat(storedCode(SIGNUP)).isNull()
    }

    @Test
    fun `비밀번호 재설정 - 25번 틀리면 매번 같은 400 EM102 본문이고 비밀번호와 코드가 그대로이며 그 뒤 정답은 200이다`() {
        val member = createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)
        val code = sentCode(PASSWORD_RESET)

        (1..REPEATS).forEach { offset ->
            val response = record(resetPassword(email, wrongCodeFor(code, offset), NEW_PASSWORD))
            assertSameBody(response, 400, errorBody(INVALID))
        }
        assertThat(storedCode(PASSWORD_RESET)).isEqualTo(code)
        assertThat(memberJpaRepository.findById(member.id).orElseThrow().password).isEqualTo(member.password)

        assertSameBody(record(resetPassword(email, code, NEW_PASSWORD)), 200, RESET_BODY)
        login(email, NEW_PASSWORD).then().statusCode(200)
    }

    @Test
    fun `임시 비밀번호를 6번 요청하면 매번 같은 200 본문이고 6통이 나가며 매번 비밀번호가 바뀌어 마지막 것만 로그인된다`() {
        createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

        repeat(TEMPORARY_REPEATS) { assertSameBody(record(sendTemporaryPassword(email)), 200, TEMPORARY_BODY) }

        val passwords = recordingEmailSender.sentTemporaryPasswords.map { it.temporaryPassword }
        assertThat(passwords).hasSize(TEMPORARY_REPEATS).doesNotHaveDuplicates()
        passwords.dropLast(1).forEach { record(login(email, it)).assertError(INVALID_EMAIL_OR_PASSWORD) }
        login(email, passwords.last()).then().statusCode(200)
        record(login(email, OLD_PASSWORD)).assertError(INVALID_EMAIL_OR_PASSWORD)
    }

    @Test
    fun `X-Forwarded-For 값이 달라도 발송·검증·임시 비밀번호 응답과 발송 수가 같다`() {
        createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

        FORWARDED_FOR.forEach { headers ->
            assertSameBody(record(sendCode(email, PASSWORD_RESET, headers)), 200, SENT_CODE_BODY)
            assertSameBody(record(sendTemporaryPassword(email, headers)), 200, TEMPORARY_BODY)
        }

        assertThat(recordingEmailSender.sentCodes).hasSize(FORWARDED_FOR.size)
        assertThat(recordingEmailSender.sentTemporaryPasswords).hasSize(FORWARDED_FOR.size)
        val lastCode = recordingEmailSender.sentCodes.last().code
        assertSameBody(record(verifyCode(email, lastCode, PASSWORD_RESET)), 200, VERIFIED_BODY)
    }

    private fun sentCode(purpose: VerificationPurpose): String {
        assertSameBody(record(sendCode(email, purpose)), 200, SENT_CODE_BODY)
        return recordingEmailSender.sentCodes.last().code
    }

    private fun storedCode(purpose: VerificationPurpose): String? =
        redisVerificationCodeManager.getVerificationCode(email, purpose.name)

    private fun record(response: Response): Response = response.also { responses.add(it) }

    private fun assertSameBody(response: Response, status: Int, body: String) {
        assertThat(response.statusCode).isEqualTo(status)
        assertThat(response.contentType).isEqualTo(JSON)
        assertThat(response.asByteArray()).isEqualTo(body.toByteArray(UTF_8))
    }

    private fun errorBody(errorCode: DomainErrorCode): String =
        """{"code":"${errorCode.code}","message":"${errorCode.message}"}"""

    private companion object {
        const val REPEATS = 25
        const val TEMPORARY_REPEATS = 6
        const val TOO_MANY_REQUESTS = 429
        const val JSON = "application/json"
        const val OLD_PASSWORD = "oldPassword123!"
        const val NEW_PASSWORD = "newPassword123!"
        const val SENT_CODE_BODY = """{"message":"인증 코드가 발송되었습니다","data":{}}"""
        const val VERIFIED_BODY = """{"message":"인증이 완료되었습니다","data":{}}"""
        const val RESET_BODY = """{"message":"비밀번호가 재설정되었습니다","data":{}}"""
        const val TEMPORARY_BODY = """{"message":"임시 비밀번호가 발송되었습니다","data":{}}"""
        val INVALID = INVALID_VERIFICATION_CODE
        val FORWARDED_FOR: List<Map<String, String>> = listOf(
            emptyMap(),
            mapOf("X-Forwarded-For" to "198.51.100.1"),
            mapOf("X-Forwarded-For" to "203.0.113.7, 10.0.0.1"),
            mapOf("X-Forwarded-For" to "2001:db8::1")
        )
        val EXISTING_CODES = listOf(
            EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED,
            EmailAuthErrorCode.INVALID_VERIFICATION_CODE,
            EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD,
            EmailAuthErrorCode.EMAIL_ALREADY_EXISTS,
            EmailAuthErrorCode.EMAIL_SEND_FAILED,
            CommonErrorCode.INVALID_INPUT,
            CommonErrorCode.REDIS_CONNECTION_FAILURE,
            CommonErrorCode.INTERNAL_SERVER_ERROR
        ).map { it.code }
    }
}
