package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendTemporaryPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.application.port.input.WithdrawMemberUseCase
import com.example.mykku.member.domain.vo.MemberPk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.security.crypto.password.PasswordEncoder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@DisplayName("임시 비밀번호 - 메일을 보내는 동안 회원 행이 바뀌어도 비밀번호만 저장하고 없어진 회원은 되살리지 않는다 (BUG-08)")
class TemporaryPasswordConcurrentChangeTest : BaseControllerTest() {

    @Autowired
    private lateinit var recordingEmailSender: RecordingEmailSender

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    @Autowired
    private lateinit var withdrawMemberUseCase: WithdrawMemberUseCase

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val email = uniqueEmail("temp-concurrent")

    @Test
    fun `메일을 보내는 동안 회원이 탈퇴하면 develop처럼 500 C402이고 메일은 한 통 나가며 회원 행을 다시 만들지 않는다`() {
        val member = saveMember()
        duringMail { withdrawMemberUseCase.execute(MemberPk(member.id)) }

        val response = sendTemporaryPassword(email)

        response.assertError(CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(recordingEmailSender.sentTemporaryPasswords).hasSize(1)
        assertThat(jdbcTemplate.queryForObject(MEMBER_COUNT, Long::class.java)).isZero()
    }

    @Test
    fun `메일을 보내는 동안 다른 요청이 닉네임과 프로필 이미지를 바꾸면 비밀번호만 바뀌고 그 변경은 남는다`() {
        val member = saveMember()
        duringMail { jdbcTemplate.update(CHANGE_PROFILE, CHANGED_NICKNAME, CHANGED_IMAGE, member.id) }

        sendTemporaryPassword(email).then().statusCode(200)

        val mailed = recordingEmailSender.sentTemporaryPasswords.single().temporaryPassword
        assertThat(jdbcTemplate.queryForMap(PROFILE, member.id))
            .containsEntry("nickname", CHANGED_NICKNAME)
            .containsEntry("profile_image", CHANGED_IMAGE)
        login(email, mailed).then().statusCode(200)
        login(email, OLD_PASSWORD).assertError(INVALID_EMAIL_OR_PASSWORD)
    }

    private fun saveMember(): MemberJpaEntity = createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

    private fun duringMail(change: () -> Unit) {
        recordingEmailSender.duringNextSend {
            CompletableFuture.runAsync(change).get(CHANGE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }
    }

    private companion object {
        const val OLD_PASSWORD = "OldPassword1!"
        const val CHANGED_NICKNAME = "바뀐닉네임"
        const val CHANGED_IMAGE = "changed.png"
        const val CHANGE_TIMEOUT_SECONDS = 10L
        const val MEMBER_COUNT = "SELECT COUNT(*) FROM member"
        const val CHANGE_PROFILE = "UPDATE member SET nickname = ?, profile_image = ? WHERE id = ?"
        const val PROFILE = "SELECT nickname, profile_image FROM member WHERE id = ?"
    }
}
