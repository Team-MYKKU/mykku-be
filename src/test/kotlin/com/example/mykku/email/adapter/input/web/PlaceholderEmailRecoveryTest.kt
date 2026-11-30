package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.resetPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendTemporaryPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.adapter.input.web.EmailAuthApi.wrongCodeFor
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_VERIFICATION_CODE
import com.example.mykku.email.exception.EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED
import com.example.mykku.email.tool.RedisVerificationCodeManager
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.domain.vo.SocialProvider
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder

@DisplayName("서버가 만든 대체 주소 회원의 재설정·이메일 로그인은 기존 401 EM201로 거부한다 (SEC-14 ③④)")
class PlaceholderEmailRecoveryTest : BaseControllerTest() {

    @Autowired
    private lateinit var recordingEmailSender: RecordingEmailSender

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    @Autowired
    private lateinit var redisVerificationCodeManager: RedisVerificationCodeManager

    @BeforeEach
    fun discardLeftoverResetCodes() {
        placeholderMembers()
            .flatMap { listOf(it.storedEmail, it.storedEmail.uppercase()) }
            .forEach { redisVerificationCodeManager.deleteVerificationCode(it, PASSWORD_RESET.name) }
    }

    @ParameterizedTest(name = "정답 코드 재설정 - {0}")
    @MethodSource("placeholderMembers")
    fun `대체 주소 회원은 받은 정답 코드로 재설정해도 미가입 재설정과 같은 401 EM201이고 비밀번호가 그대로이며 코드는 폐기된다`(
        case: PlaceholderCase
    ) {
        val unregistered = capture(resetWithIssuedCode(uniqueEmail("unregistered")))
        val member = save(case, password = null)

        val response = resetWithIssuedCode(case.storedEmail)

        assertThat(capture(response)).isEqualTo(unregistered)
        assertThat(storedPassword(member)).isNull()
        assertThat(storedCode(case.storedEmail)).isNull()
        assertThat(recordingEmailSender.sentCodes.last().to).isEqualTo(case.storedEmail)
    }

    @ParameterizedTest(name = "이메일 로그인 - {0}")
    @MethodSource("placeholderMembers")
    fun `비밀번호를 넣어 둔 대체 주소 회원의 이메일 로그인은 비밀번호가 맞든 틀리든 소셜 계정 로그인과 같은 401 EM201이다`(
        case: PlaceholderCase
    ) {
        val socialAccount = capture(login(saveSocialWithoutPassword().email, OLD_PASSWORD))
        val member = save(case, password = passwordEncoder.encode(OLD_PASSWORD))
        val before = storedPassword(member)

        assertThat(capture(login(case.storedEmail, OLD_PASSWORD))).isEqualTo(socialAccount)
        assertThat(capture(login(case.storedEmail, WRONG_PASSWORD))).isEqualTo(socialAccount)
        assertThat(storedPassword(member)).isEqualTo(before)
    }

    @ParameterizedTest(name = "코드 검증 먼저 - {0}")
    @MethodSource("placeholderMembers")
    fun `대체 주소 회원의 재설정도 코드 검증이 먼저라 틀린 코드는 400 EM102로 코드가 남고 코드가 없으면 400 EM101이다`(
        case: PlaceholderCase
    ) {
        val member = save(case, password = null)
        resetPassword(case.storedEmail, UNSENT_CODE, NEW_PASSWORD).assertError(VERIFICATION_CODE_EXPIRED)
        val code = issuedCode(case.storedEmail)

        resetPassword(case.storedEmail, wrongCodeFor(code), NEW_PASSWORD).assertError(INVALID_VERIFICATION_CODE)

        assertThat(storedCode(case.storedEmail)).isEqualTo(code)
        assertThat(storedPassword(member)).isNull()
    }

    @ParameterizedTest(name = "대소문자 변형 - {0}")
    @MethodSource("placeholderMembers")
    fun `대소문자만 다른 대체 주소로 요청해도 재설정과 이메일 로그인이 같은 401 EM201이고 비밀번호가 그대로다`(
        case: PlaceholderCase
    ) {
        val unregistered = capture(resetWithIssuedCode(uniqueEmail("unregistered")))
        val socialAccount = capture(login(saveSocialWithoutPassword().email, OLD_PASSWORD))
        val member = save(case, password = passwordEncoder.encode(OLD_PASSWORD))
        val before = storedPassword(member)
        val variant = case.storedEmail.uppercase()

        assertThat(capture(resetWithIssuedCode(variant))).isEqualTo(unregistered)
        assertThat(capture(login(variant, OLD_PASSWORD))).isEqualTo(socialAccount)
        assertThat(storedPassword(member)).isEqualTo(before)
    }

    @ParameterizedTest(name = "임시 비밀번호 - {0}")
    @MethodSource("placeholderMembers")
    fun `대체 주소 회원도 임시 비밀번호는 지금처럼 그 주소로 발급되지만 그 비밀번호로 이메일 로그인은 401 EM201이다`(
        case: PlaceholderCase
    ) {
        val socialAccount = capture(login(saveSocialWithoutPassword().email, OLD_PASSWORD))
        val member = save(case, password = null)

        assertThat(sendTemporaryPassword(case.storedEmail).statusCode).isEqualTo(200)
        val sent = recordingEmailSender.sentTemporaryPasswords.single()

        assertThat(sent.to).isEqualTo(case.storedEmail)
        assertThat(passwordEncoder.matches(sent.temporaryPassword, storedPassword(member))).isTrue()
        assertThat(capture(login(case.storedEmail, sent.temporaryPassword))).isEqualTo(socialAccount)
    }

    private fun resetWithIssuedCode(email: String): Response =
        resetPassword(email, issuedCode(email), NEW_PASSWORD)

    private fun issuedCode(email: String): String {
        sendCode(email, PASSWORD_RESET).then().statusCode(200)
        return recordingEmailSender.sentCodes.last { it.to == email }.code
    }

    private fun save(case: PlaceholderCase, password: String?): MemberJpaEntity = memberJpaRepository.save(
        MemberJpaEntity(
            memberId = null,
            nickname = null,
            profileImage = "",
            provider = case.provider,
            socialId = case.socialId,
            email = case.storedEmail,
            password = password
        )
    )

    private fun saveSocialWithoutPassword(): MemberJpaEntity =
        createAndSaveMember(memberId = null, email = uniqueEmail("google"), socialId = "google-9001")

    private fun storedPassword(member: MemberJpaEntity): String? =
        memberJpaRepository.findById(member.id).orElseThrow().password

    private fun storedCode(email: String): String? =
        redisVerificationCodeManager.getVerificationCode(email, PASSWORD_RESET.name)

    private fun capture(response: Response): CapturedResponse =
        CapturedResponse(response.statusCode, response.header("Content-Type"), response.asByteArray().toList())

    data class CapturedResponse(val status: Int, val contentType: String?, val body: List<Byte>)

    data class PlaceholderCase(val provider: SocialProvider, val socialId: String) {
        val storedEmail: String = provider.placeholderEmail(socialId)!!

        override fun toString(): String = "${provider.name} $storedEmail"
    }

    companion object {
        private const val OLD_PASSWORD = "oldPassword123!"
        private const val NEW_PASSWORD = "newPassword123!"
        private const val WRONG_PASSWORD = "wrongPassword123!"
        private const val UNSENT_CODE = "123456"

        @JvmStatic
        fun placeholderMembers(): List<PlaceholderCase> = listOf(
            PlaceholderCase(SocialProvider.KAKAO, "8001"),
            PlaceholderCase(SocialProvider.NAVER, "naver-8002"),
            PlaceholderCase(SocialProvider.APPLE, "001234.abcdef.8003")
        )
    }
}
