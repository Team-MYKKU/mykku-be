package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.resetPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendTemporaryPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.domain.vo.SocialProvider
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("같은 이메일 회원이 한 명인 GOOGLE 소셜 회원의 비밀번호 재설정·임시 비밀번호·이메일 로그인 현재 동작 (BUG-02 단건)")
class SingleEmailMemberRecoveryControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var recordingEmailSender: RecordingEmailSender

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    @Autowired
    private lateinit var tokenProvider: TokenProvider

    private val email = uniqueEmail("single-google")

    @Test
    fun `실제 이메일을 가진 GOOGLE 단건 회원은 받은 코드로 재설정하면 200이고 새 비밀번호 이메일 로그인이 그 회원으로 200이다`() {
        val decoy = saveDecoy()
        val member = saveGoogleMember()

        assertBody(resetPassword(email, issuedResetCode(), NEW_PASSWORD), 200, RESET_BODY)

        assertLoginOf(member, NEW_PASSWORD)
        assertThat(storedIdentity(member)).containsExactly(SocialProvider.GOOGLE, GOOGLE_ID, email)
        assertPasswordUnchanged(decoy)
    }

    @Test
    fun `같은 GOOGLE 단건 회원은 재설정 뒤 임시 비밀번호도 200으로 받고 그 비밀번호 로그인만 200이며 재설정한 비밀번호는 401 EM201이다`() {
        val decoy = saveDecoy()
        val member = saveGoogleMember()
        resetPassword(email, issuedResetCode(), NEW_PASSWORD).then().statusCode(200)

        assertBody(sendTemporaryPassword(email), 200, TEMPORARY_BODY)

        val sent = recordingEmailSender.sentTemporaryPasswords.single()
        assertThat(sent.to).isEqualTo(email)
        assertLoginOf(member, sent.temporaryPassword)
        login(email, NEW_PASSWORD).assertError(INVALID_EMAIL_OR_PASSWORD)
        assertPasswordUnchanged(decoy)
    }

    private fun saveDecoy(): MemberJpaEntity =
        createAndSaveEmailMember(uniqueEmail("single-decoy"), passwordEncoder.encode(DECOY_PASSWORD)!!)

    private fun saveGoogleMember(): MemberJpaEntity {
        val member = createAndSaveMember(
            memberId = "singlegoogle", nickname = "구글단건", email = email, socialId = GOOGLE_ID
        )
        assertThat(listOf(member.provider, member.password)).containsExactly(SocialProvider.GOOGLE, null)
        return member
    }

    private fun issuedResetCode(): String {
        sendCode(email, PASSWORD_RESET).then().statusCode(200)
        return recordingEmailSender.sentCodes.single { it.to == email && it.purpose == PASSWORD_RESET }.code
    }

    private fun assertLoginOf(member: MemberJpaEntity, password: String) {
        val accessToken = login(email, password).then()
            .statusCode(200)
            .body("data.isExistingUser", equalTo(true))
            .body("data.member.email", equalTo(email))
            .body("data.member.memberId", equalTo(member.memberId))
            .extract().path<String>("data.accessToken")
        assertThat(tokenProvider.getMemberIdFromToken(accessToken)).isEqualTo(member.id)
    }

    private fun storedIdentity(member: MemberJpaEntity): List<Any?> =
        memberJpaRepository.findById(member.id).orElseThrow().let { listOf(it.provider, it.socialId, it.email) }

    private fun assertPasswordUnchanged(member: MemberJpaEntity) {
        assertThat(memberJpaRepository.findById(member.id).orElseThrow().password).isEqualTo(member.password)
    }

    private fun assertBody(response: Response, status: Int, body: String) {
        assertThat(response.statusCode).isEqualTo(status)
        assertThat(response.asByteArray()).isEqualTo(body.toByteArray(UTF_8))
    }

    companion object {
        private const val GOOGLE_ID = "google-single-81"
        private const val NEW_PASSWORD = "newPassword123!"
        private const val DECOY_PASSWORD = "decoyPassword123!"
        private const val RESET_BODY = """{"message":"비밀번호가 재설정되었습니다","data":{}}"""
        private const val TEMPORARY_BODY = """{"message":"임시 비밀번호가 발송되었습니다","data":{}}"""
    }
}
