package com.example.mykku.auth.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.adapter.input.web.SessionApi.IssuedTokens
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.email.adapter.input.web.EmailAuthApi
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder
import java.time.Duration
import java.time.Instant

@DisplayName("세션 토큰 현재 규약 고정 - 갱신·로그아웃·비밀번호 변경·재설정·임시 비밀번호 뒤에도 기존 토큰은 만료까지 200 (SEC-09)")
class SessionTokenLifetimePinTest : BaseControllerTest() {

    @Autowired
    private lateinit var recordingEmailSender: RecordingEmailSender

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    private val email = EmailAuthApi.uniqueEmail("session")

    @BeforeEach
    fun saveEmailMember() {
        createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)
    }

    @Test
    fun `갱신 뒤 이전 리프레시 토큰을 다시 보내도 200이다`() {
        val issued = emailLogin()
        val issuedSecond = Instant.now().epochSecond
        await().atMost(Duration.ofSeconds(3)).until { Instant.now().epochSecond > issuedSecond }

        val rotated = refreshed(issued.refresh)
        assertThat(rotated.refresh).isNotEqualTo(issued.refresh)

        SessionApi.refresh(issued.refresh).then().statusCode(200)
        SessionApi.refresh(rotated.refresh).then().statusCode(200)
    }

    @Test
    fun `로그아웃한 뒤에도 기존 액세스 토큰과 리프레시 토큰은 200이다`() {
        val issued = emailLogin()

        SessionApi.logout(issued.access, DEVICE_ID).then().statusCode(200)

        assertStillAccepted(issued)
    }

    @Test
    fun `비밀번호를 바꾼 뒤에도 기존 액세스 토큰과 리프레시 토큰은 200이다`() {
        val issued = emailLogin()

        SessionApi.changePassword(issued.access, OLD_PASSWORD, NEW_PASSWORD).then().statusCode(200)

        EmailAuthApi.login(email, NEW_PASSWORD).then().statusCode(200)
        assertStillAccepted(issued)
    }

    @Test
    fun `비밀번호를 재설정한 뒤에도 기존 액세스 토큰과 리프레시 토큰은 200이다`() {
        val issued = emailLogin()
        EmailAuthApi.sendCode(email, PASSWORD_RESET).then().statusCode(200)
        val code = recordingEmailSender.sentCodes.single().code

        EmailAuthApi.resetPassword(email, code, NEW_PASSWORD).then().statusCode(200)

        EmailAuthApi.login(email, NEW_PASSWORD).then().statusCode(200)
        assertStillAccepted(issued)
    }

    @Test
    fun `임시 비밀번호를 받은 뒤에도 기존 액세스 토큰과 리프레시 토큰은 200이다`() {
        val issued = emailLogin()

        EmailAuthApi.sendTemporaryPassword(email).then().statusCode(200)

        EmailAuthApi.login(email, recordingEmailSender.sentTemporaryPasswords.single().temporaryPassword)
            .then().statusCode(200)
        assertStillAccepted(issued)
    }

    private fun emailLogin(): IssuedTokens =
        SessionApi.tokensOf(EmailAuthApi.login(email, OLD_PASSWORD).then().statusCode(200).extract().response())

    private fun refreshed(refreshToken: String): IssuedTokens =
        SessionApi.tokensOf(SessionApi.refresh(refreshToken).then().statusCode(200).extract().response())

    private fun assertStillAccepted(issued: IssuedTokens) {
        SessionApi.myProfile(issued.access).then().statusCode(200)
        SessionApi.refresh(issued.refresh).then().statusCode(200)
    }

    private companion object {
        const val OLD_PASSWORD = "oldPassword123!"
        const val NEW_PASSWORD = "newPassword123!"
        const val DEVICE_ID = "session-device-1"
    }
}
