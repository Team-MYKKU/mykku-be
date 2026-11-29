package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.config.RecordingEmailSender.SentCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.resetPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendTemporaryPassword
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.exception.EmailAuthErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.domain.vo.SocialProvider
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("대체 주소 판정 회귀 기준 - 서버가 만든 대체 주소가 아닌 회원의 재설정·로그인·발송과 기존 401 EM201 바이트 (SEC-14)")
class PlaceholderEmailRegressionPinTest : BaseControllerTest() {

    @Autowired
    private lateinit var recordingEmailSender: RecordingEmailSender

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    @ParameterizedTest(name = "재설정 - {0}")
    @MethodSource("nonPlaceholderMembers")
    fun `대체 주소가 아닌 회원은 받은 코드로 재설정하면 200이고 비밀번호가 바뀌어 새 비밀번호 이메일 로그인이 200이다`(case: MemberCase) {
        val member = save(case)

        assertBody(sendCode(case.email, PASSWORD_RESET), 200, SENT_CODE_BODY)
        val sent = recordingEmailSender.sentCodes.single()
        assertThat(sent).isEqualTo(SentCode(case.email, sent.code, PASSWORD_RESET))

        assertBody(resetPassword(case.email, sent.code, NEW_PASSWORD), 200, RESET_BODY)
        assertThat(passwordEncoder.matches(NEW_PASSWORD, storedPassword(member))).isTrue()
        login(case.email, NEW_PASSWORD).then().statusCode(200)
    }

    @ParameterizedTest(name = "임시 비밀번호 - {0}")
    @MethodSource("nonPlaceholderMembers")
    fun `대체 주소가 아닌 회원은 임시 비밀번호를 그 주소로 받고 그 비밀번호로 이메일 로그인이 200이다`(case: MemberCase) {
        save(case)

        assertBody(sendTemporaryPassword(case.email), 200, TEMPORARY_BODY)
        val sent = recordingEmailSender.sentTemporaryPasswords.single()
        assertThat(sent.to).isEqualTo(case.email)

        login(case.email, sent.temporaryPassword).then().statusCode(200)
    }

    @Test
    fun `대체 주소 회원과 EMAIL 회원이 같은 이메일을 쓰면 PASSWORD_RESET 코드 발송은 200이고 그 주소로 메일이 나간다`() {
        val email = SocialProvider.KAKAO.placeholderEmail(SHARED_SOCIAL_ID)!!
        save(MemberCase("대체 주소 카카오 회원", SocialProvider.KAKAO, SHARED_SOCIAL_ID, email))
        save(MemberCase("같은 주소 EMAIL 회원", SocialProvider.EMAIL, null, email))

        assertBody(sendCode(email, PASSWORD_RESET), 200, SENT_CODE_BODY)

        assertThat(recordingEmailSender.sentCodes.map { it.to to it.purpose }).containsExactly(email to PASSWORD_RESET)
    }

    @Test
    fun `가입되지 않은 이메일로 받은 코드로 재설정하면 401 application json EM201 바이트다`() {
        val email = EmailAuthApi.uniqueEmail("unregistered")
        sendCode(email, PASSWORD_RESET).then().statusCode(200)
        val code = recordingEmailSender.sentCodes.single().code

        assertEm201Bytes(resetPassword(email, code, NEW_PASSWORD))
    }

    @Test
    fun `비밀번호가 없는 소셜 가입 회원의 이메일 로그인은 401 application json EM201 바이트다`() {
        val case = MemberCase("이메일을 준 구글 회원", SocialProvider.GOOGLE, "google-7007", "fan7007@example.com")
        save(case)

        assertEm201Bytes(login(case.email, NEW_PASSWORD))
    }

    private fun save(case: MemberCase): MemberJpaEntity = memberJpaRepository.save(
        MemberJpaEntity(
            memberId = null,
            nickname = null,
            profileImage = "",
            provider = case.provider,
            socialId = case.socialId,
            email = case.email,
            password = if (case.provider == SocialProvider.EMAIL) passwordEncoder.encode(OLD_PASSWORD) else null
        )
    )

    private fun storedPassword(member: MemberJpaEntity): String? =
        memberJpaRepository.findById(member.id).orElseThrow().password

    private fun assertBody(response: Response, status: Int, body: String) {
        assertThat(response.statusCode).isEqualTo(status)
        assertThat(response.asByteArray()).isEqualTo(body.toByteArray(UTF_8))
    }

    private fun assertEm201Bytes(response: Response) {
        assertThat(response.statusCode).isEqualTo(401)
        assertThat(response.header("Content-Type")).isEqualTo("application/json")
        assertThat(response.asByteArray()).isEqualTo(EM201_BODY.toByteArray(UTF_8))
    }

    data class MemberCase(val label: String, val provider: SocialProvider, val socialId: String?, val email: String) {
        override fun toString(): String = label
    }

    companion object {
        private const val OLD_PASSWORD = "oldPassword123!"
        private const val NEW_PASSWORD = "newPassword123!"
        private const val SHARED_SOCIAL_ID = "5005"
        private const val SENT_CODE_BODY = """{"message":"인증 코드가 발송되었습니다","data":{}}"""
        private const val RESET_BODY = """{"message":"비밀번호가 재설정되었습니다","data":{}}"""
        private const val TEMPORARY_BODY = """{"message":"임시 비밀번호가 발송되었습니다","data":{}}"""
        private val EM201 = EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD
        private val EM201_BODY = """{"code":"${EM201.code}","message":"${EM201.message}"}"""

        @JvmStatic
        fun nonPlaceholderMembers(): List<MemberCase> = listOf(
            MemberCase("이메일을 준 카카오 회원", SocialProvider.KAKAO, "1001", "fan1001@kakao.com"),
            MemberCase("이메일을 준 네이버 회원", SocialProvider.NAVER, "naver-2002", "fan2002@naver.com"),
            MemberCase("애플이 준 릴레이 주소 회원", SocialProvider.APPLE, "apple-6006", "relay6006@privaterelay.appleid.com"),
            MemberCase("대체 주소 형식이지만 socialId가 다른 카카오 회원", SocialProvider.KAKAO, "3003", "kakao_9999@kakao.com"),
            MemberCase("kakao_ 실주소를 쓰는 EMAIL 회원", SocialProvider.EMAIL, null, "kakao_4004@kakao.com"),
            MemberCase("naver_ 실주소를 쓰는 EMAIL 회원", SocialProvider.EMAIL, null, "naver_4005@naver.com")
        )
    }
}
