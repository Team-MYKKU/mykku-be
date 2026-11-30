package com.example.mykku.email.adapter.input.web

import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendTemporaryPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.adapter.input.web.EmailAuthApi.verifyCode
import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.exception.EmailAuthErrorCode.EMAIL_SEND_FAILED
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_VERIFICATION_CODE
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("이메일 인증 트랜잭션 경계를 옮기기 전 고정 - SMTP 실패에도 코드 교체, 칭호(role) 있는 회원의 임시 비밀번호 (BUG-08)")
class EmailAuthBoundaryPinTest : EmailAuthConnectionTestSupport() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val email = uniqueEmail("boundary")

    @ParameterizedTest(name = "SMTP 실패 뒤 코드 교체 - {0}")
    @EnumSource(VerificationPurpose::class)
    fun `메일 발송이 실패해도(500 EM401) 저장 코드가 새 값으로 바뀌어 메일로 받은 이전 코드는 400 EM102이고 저장된 새 코드는 200이다`(
        purpose: VerificationPurpose
    ) {
        sendCode(email, purpose).then().statusCode(200)
        val mailed = recordingEmailSender.sentCodes.single().code

        val replaced = failSendUntilReplaced(mailed, purpose)

        assertThat(recordingEmailSender.sentCodes).hasSize(1)
        verifyCode(email, mailed, purpose).assertError(INVALID_VERIFICATION_CODE)
        verifyCode(email, replaced, purpose).then().statusCode(200)
    }

    @Test
    fun `칭호(role)가 있는 회원도 임시 비밀번호 발급은 200이고 메일로 받은 값으로만 로그인되며 role은 그대로다`() {
        val role = roleJpaRepository.save(RoleJpaEntity(name = ROLE_NAME))
        val member = createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!, role = role)

        sendTemporaryPassword(email).then().statusCode(200)

        val issued = recordingEmailSender.sentTemporaryPasswords.single().temporaryPassword
        login(email, issued).then().statusCode(200)
        login(email, OLD_PASSWORD).assertError(INVALID_EMAIL_OR_PASSWORD)
        assertThat(roleIdOf(member)).isEqualTo(role.id)
    }

    @Test
    fun `칭호(role)가 있는 회원의 임시 비밀번호 메일이 실패하면 500 EM401이고 기존 비밀번호와 role이 그대로다`() {
        val role = roleJpaRepository.save(RoleJpaEntity(name = ROLE_NAME))
        val member = createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!, role = role)
        recordingEmailSender.failNext()

        sendTemporaryPassword(email).assertError(EMAIL_SEND_FAILED)

        assertThat(storedPassword(member)).isEqualTo(member.password)
        login(email, OLD_PASSWORD).then().statusCode(200)
        assertThat(roleIdOf(member)).isEqualTo(role.id)
    }

    private fun failSendUntilReplaced(mailed: String, purpose: VerificationPurpose): String {
        repeat(MAX_FAILED_SENDS) {
            recordingEmailSender.failNext()
            sendCode(email, purpose).assertError(EMAIL_SEND_FAILED)
            val stored = checkNotNull(storedCode(email, purpose)) { "발송 실패 뒤 저장된 코드가 없습니다" }
            if (stored != mailed) return stored
        }
        throw AssertionError("발송 실패 ${MAX_FAILED_SENDS}번 모두 저장 코드가 메일로 받은 코드와 같았습니다")
    }

    private fun roleIdOf(member: MemberJpaEntity): Long? =
        jdbcTemplate.queryForObject(ROLE_ID_QUERY, Long::class.javaObjectType, member.id)

    private companion object {
        const val ROLE_NAME = "경계 고정 칭호"
        const val MAX_FAILED_SENDS = 5
        const val ROLE_ID_QUERY = "SELECT role_id FROM member WHERE id = ?"
    }
}
