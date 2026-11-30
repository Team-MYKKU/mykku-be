package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendTemporaryPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.exception.EmailAuthErrorCode.EMAIL_SEND_FAILED
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.anEmptyMap
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder

@DisplayName("임시 비밀번호 발송 현재 규약 고정 (TEST-011)")
class TemporaryPasswordControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var recordingEmailSender: RecordingEmailSender

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    private val email = uniqueEmail("temporary")

    @Test
    fun `발급은 200과 빈 data를 주고 요청 주소로 대문자2·소문자4·숫자2·특수문자2의 10자 비밀번호를 보내며 그 비밀번호로 로그인하면 200이다`() {
        saveEmailMember(email, OLD_PASSWORD)

        sendTemporaryPassword(email).then()
            .statusCode(200)
            .body("message", equalTo(ISSUED_MESSAGE))
            .body("data", anEmptyMap<String, Any>())

        val sent = recordingEmailSender.sentTemporaryPasswords.single()
        assertThat(sent.to).isEqualTo(email)
        assertThat(sent.temporaryPassword).hasSize(10)
        assertThat(composition(sent.temporaryPassword)).containsExactly(2, 4, 2, 2)
        login(email, sent.temporaryPassword).then().statusCode(200)
    }

    @Test
    @DisplayName("현재 규약 고정 - 임시 비밀번호를 발급하면 기존 비밀번호 로그인은 401 EM201이다")
    fun `현재 규약 고정 - 임시 비밀번호를 발급하면 기존 비밀번호 로그인은 401 EM201이다`() {
        saveEmailMember(email, OLD_PASSWORD)

        sendTemporaryPassword(email).then().statusCode(200)

        login(email, OLD_PASSWORD).assertError(INVALID_EMAIL_OR_PASSWORD)
    }

    @Test
    fun `가입되지 않은 이메일이면 401 EM201이고 메일을 보내지 않는다`() {
        createAndSaveEmailMember(uniqueEmail("other"), passwordEncoder.encode(OLD_PASSWORD)!!)

        sendTemporaryPassword(email).assertError(INVALID_EMAIL_OR_PASSWORD)

        assertThat(recordingEmailSender.sentTemporaryPasswords).isEmpty()
        assertThat(memberJpaRepository.findByEmail(email)).isNull()
    }

    @Test
    fun `메일 발송이 실패하면 500 EM401이고 비밀번호 변경이 롤백되어 저장된 해시와 기존 비밀번호 로그인이 그대로다`() {
        val member = saveEmailMember(email, OLD_PASSWORD)
        recordingEmailSender.failNext()

        sendTemporaryPassword(email).assertError(EMAIL_SEND_FAILED)

        assertThat(storedPassword(member)).isEqualTo(member.password)
        assertThat(recordingEmailSender.sentTemporaryPasswords).isEmpty()
        login(email, OLD_PASSWORD).then().statusCode(200)
    }

    @Test
    @DisplayName("현재 규약 고정 - 비밀번호가 없는 소셜 가입 회원도 임시 비밀번호로 이메일 로그인하면 200이다")
    fun `현재 규약 고정 - 비밀번호가 없는 소셜 가입 회원도 임시 비밀번호로 이메일 로그인하면 200이다`() {
        val member = createAndSaveMember(memberId = null, email = email, socialId = "temporary-social")
        assertThat(member.password).isNull()

        sendTemporaryPassword(email).then().statusCode(200)

        val temporaryPassword = recordingEmailSender.sentTemporaryPasswords.single().temporaryPassword
        login(email, temporaryPassword).then().statusCode(200)
        assertThat(passwordEncoder.matches(temporaryPassword, storedPassword(member))).isTrue()
    }

    @Test
    @DisplayName("현재 규약 고정 - 두 번 연속 발급하면 직전 임시 비밀번호는 401 EM201이고 마지막 것만 200이다")
    fun `현재 규약 고정 - 두 번 연속 발급하면 직전 임시 비밀번호는 401 EM201이고 마지막 것만 200이다`() {
        saveEmailMember(email, OLD_PASSWORD)

        sendTemporaryPassword(email).then().statusCode(200)
        sendTemporaryPassword(email).then().statusCode(200)

        val (first, last) = recordingEmailSender.sentTemporaryPasswords.map { it.temporaryPassword }
        assertThat(last).isNotEqualTo(first)
        login(email, first).assertError(INVALID_EMAIL_OR_PASSWORD)
        login(email, last).then().statusCode(200)
    }

    @Test
    @DisplayName("현재 규약 고정 - 수신 주소는 저장된 회원 이메일이 아니라 요청한 email 문자열 그대로다")
    fun `현재 규약 고정 - 수신 주소는 저장된 회원 이메일이 아니라 요청한 email 문자열 그대로다`() {
        saveEmailMember(email, OLD_PASSWORD)
        val requested = email.uppercase()

        sendTemporaryPassword(requested).then().statusCode(200)

        val sent = recordingEmailSender.sentTemporaryPasswords.single()
        assertThat(sent.to).isEqualTo(requested).isNotEqualTo(email)
        login(email, sent.temporaryPassword).then().statusCode(200)
    }

    private fun composition(password: String): List<Int> = listOf(
        password.count { it in 'A'..'Z' },
        password.count { it in 'a'..'z' },
        password.count { it in '0'..'9' },
        password.count { it in SPECIAL_CHARACTERS }
    )

    private fun saveEmailMember(address: String, rawPassword: String): MemberJpaEntity =
        createAndSaveEmailMember(address, passwordEncoder.encode(rawPassword)!!)

    private fun storedPassword(member: MemberJpaEntity): String? =
        memberJpaRepository.findById(member.id).orElseThrow().password

    private companion object {
        const val OLD_PASSWORD = "oldPassword123!"
        const val ISSUED_MESSAGE = "임시 비밀번호가 발송되었습니다"
        const val SPECIAL_CHARACTERS = "!@#$%^&*"
    }
}
