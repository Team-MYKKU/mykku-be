package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.resetPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendTemporaryPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.signup
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.adapter.input.web.EmailAuthApi.wrongCodeFor
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.domain.VerificationPurpose.SIGNUP
import com.example.mykku.email.exception.EmailAuthErrorCode.EMAIL_ALREADY_EXISTS
import com.example.mykku.email.exception.EmailAuthErrorCode.EMAIL_SEND_FAILED
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_VERIFICATION_CODE
import com.example.mykku.email.exception.EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.domain.vo.SocialProvider
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.security.crypto.password.PasswordEncoder
import java.nio.charset.StandardCharsets.UTF_8
import java.util.Locale

@DisplayName(
    "같은 이메일 회원이 여럿이면 이메일 로그인·재설정·임시 비밀번호는 정한 한 행(EMAIL 회원 우선, 다음 가장 작은 id)에 " +
        "단건과 같은 응답을 내고 나머지 행은 그대로다 (BUG-02)"
)
class DuplicateEmailMemberControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var recordingEmailSender: RecordingEmailSender

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    @Autowired
    private lateinit var tokenProvider: TokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val email = uniqueEmail("duplicate-email")

    @Test
    fun `EMAIL 회원과 같은 이메일의 GOOGLE 회원이 있으면 맞는 비밀번호의 이메일 로그인은 EMAIL 회원으로 200이고 행이 그대로다`() {
        val (emailMember, _) = saveEmailAndGoogleMembers(email, email)
        val rows = memberRows()

        assertLoginOf(emailMember, email, PASSWORD)

        assertThat(memberRows()).isEqualTo(rows)
    }

    @Test
    fun `어느 행과도 맞지 않는 비밀번호의 이메일 로그인은 단건과 같은 401 EM201이고 행이 그대로다`() {
        saveEmailAndGoogleMembers(email, email)
        val rows = memberRows()

        login(email, NEW_PASSWORD).assertError(INVALID_EMAIL_OR_PASSWORD)

        assertThat(memberRows()).isEqualTo(rows)
    }

    @Test
    fun `비밀번호가 GOOGLE 행만 맞으면 GOOGLE 회원으로 로그인하고 두 행이 모두 맞으면 EMAIL 회원으로 로그인한다`() {
        val (emailMember, google) = saveEmailAndGoogleMembers(email, email)
        storePassword(google, SOCIAL_PASSWORD)

        assertLoginOf(google, email, SOCIAL_PASSWORD)

        storePassword(google, PASSWORD)
        assertLoginOf(emailMember, email, PASSWORD)
    }

    @Test
    fun `GOOGLE 회원의 id가 더 작아도 EMAIL 회원이 먼저라 로그인·재설정·임시 비밀번호는 EMAIL 회원 기준이다`() {
        val google = saveSocialMember(SocialProvider.GOOGLE, GOOGLE_ID, email, "dupgoogle")
        storePassword(google, PASSWORD)
        val emailMember = createAndSaveEmailMember(email, passwordEncoder.encode(PASSWORD)!!, memberId = "dupemail")

        assertLoginOf(emailMember, email, PASSWORD)
        assertBody(resetPassword(email, issuedResetCode(email), NEW_PASSWORD), 200, RESET_BODY)
        assertLoginOf(emailMember, email, NEW_PASSWORD)
        assertBody(sendTemporaryPassword(email), 200, TEMPORARY_BODY)

        assertLoginOf(emailMember, email, recordingEmailSender.sentTemporaryPasswords.single().temporaryPassword)
        assertLoginOf(google, email, PASSWORD)
    }

    @Test
    fun `EMAIL 행이 없으면 비밀번호가 맞는 행 중 가장 작은 id 회원으로 로그인한다`() {
        val google = saveSocialMember(SocialProvider.GOOGLE, "google-dup-31", email, "dupgoogle")
        val kakao = saveSocialMember(SocialProvider.KAKAO, "kakao-dup-31", email, "dupkakao")
        listOf(google, kakao).forEach { storePassword(it, SOCIAL_PASSWORD) }

        assertLoginOf(google, email, SOCIAL_PASSWORD)

        storePassword(google, PASSWORD)
        assertLoginOf(kakao, email, SOCIAL_PASSWORD)
    }

    @Test
    fun `대체 주소 행은 id가 더 작고 비밀번호가 맞아도 로그인·재설정·임시 비밀번호 대상이 아니고 같은 주소의 다른 회원이 대상이다`() {
        val placeholderEmail = "kakao_$KAKAO_ID@kakao.com"
        val placeholder = saveSocialMember(SocialProvider.KAKAO, KAKAO_ID, placeholderEmail, "dupplaceholder")
        val google = saveSocialMember(SocialProvider.GOOGLE, "google-dup-41", placeholderEmail, "dupgoogle")
        listOf(placeholder, google).forEach { storePassword(it, SOCIAL_PASSWORD) }
        val placeholderPassword = passwordOf(placeholder)

        assertLoginOf(google, placeholderEmail, SOCIAL_PASSWORD)

        assertBody(resetPassword(placeholderEmail, issuedResetCode(placeholderEmail), NEW_PASSWORD), 200, RESET_BODY)
        assertLoginOf(google, placeholderEmail, NEW_PASSWORD)
        assertBody(sendTemporaryPassword(placeholderEmail), 200, TEMPORARY_BODY)
        assertLoginOf(google, placeholderEmail, recordingEmailSender.sentTemporaryPasswords.single().temporaryPassword)
        assertThat(passwordOf(placeholder)).isEqualTo(placeholderPassword)
    }

    @Test
    fun `재설정은 받은 정답 코드로 EMAIL 회원의 비밀번호만 바꿔 200이고 코드를 소모해 같은 코드 재시도는 400 EM101이다`() {
        val (emailMember, google) = saveEmailAndGoogleMembers(email, email)
        val code = issuedResetCode(email)

        assertBody(resetPassword(email, code, NEW_PASSWORD), 200, RESET_BODY)

        assertThat(passwordOf(google)).isNull()
        resetPassword(email, code, NEW_PASSWORD).assertError(VERIFICATION_CODE_EXPIRED)
        assertLoginOf(emailMember, email, NEW_PASSWORD)
        login(email, PASSWORD).assertError(INVALID_EMAIL_OR_PASSWORD)
    }

    @Test
    fun `재설정 코드가 틀리거나 없으면 회원을 고르기 전에 지금처럼 400 EM102·EM101이고 두 행의 비밀번호가 그대로다`() {
        val (emailMember, google) = saveEmailAndGoogleMembers(email, email)
        resetPassword(email, "000000", NEW_PASSWORD).assertError(VERIFICATION_CODE_EXPIRED)
        val code = issuedResetCode(email)

        resetPassword(email, wrongCodeFor(code), NEW_PASSWORD).assertError(INVALID_VERIFICATION_CODE)

        assertThat(listOf(passwordOf(emailMember), passwordOf(google))).containsExactly(emailMember.password, null)
    }

    @Test
    fun `임시 비밀번호는 EMAIL 회원에게 발급돼 200이고 메일은 요청 주소로 한 번 나가며 GOOGLE 회원의 비밀번호는 그대로다`() {
        val (emailMember, google) = saveEmailAndGoogleMembers(email, email)

        assertBody(sendTemporaryPassword(email), 200, TEMPORARY_BODY)

        val sent = recordingEmailSender.sentTemporaryPasswords.single()
        assertThat(sent.to).isEqualTo(email)
        assertLoginOf(emailMember, email, sent.temporaryPassword)
        assertThat(passwordOf(google)).isNull()
    }

    @Test
    fun `EMAIL 행이 없으면 재설정과 임시 비밀번호는 가장 작은 id 회원에 적용된다`() {
        val google = saveSocialMember(SocialProvider.GOOGLE, "google-dup-51", email, "dupgoogle")
        val kakao = saveSocialMember(SocialProvider.KAKAO, "kakao-dup-51", email, "dupkakao")

        assertBody(resetPassword(email, issuedResetCode(email), NEW_PASSWORD), 200, RESET_BODY)
        assertLoginOf(google, email, NEW_PASSWORD)
        assertBody(sendTemporaryPassword(email), 200, TEMPORARY_BODY)

        assertLoginOf(google, email, recordingEmailSender.sentTemporaryPasswords.single().temporaryPassword)
        assertThat(passwordOf(kakao)).isNull()
    }

    @Test
    fun `임시 비밀번호 메일 발송이 실패하면 단건과 같은 500 EM401이고 어느 행의 비밀번호도 바뀌지 않는다`() {
        val (emailMember, google) = saveEmailAndGoogleMembers(email, email)
        recordingEmailSender.failNext()

        sendTemporaryPassword(email).assertError(EMAIL_SEND_FAILED)

        assertThat(listOf(passwordOf(emailMember), passwordOf(google))).containsExactly(emailMember.password, null)
    }

    @Test
    fun `대소문자만 다른 이메일의 두 회원도 같은 후보라 어느 표기로 요청해도 EMAIL 회원 기준으로 처리된다`() {
        val upperCase = email.uppercase()
        val (emailMember, google) = saveEmailAndGoogleMembers(email, upperCase)

        assertLoginOf(emailMember, upperCase, PASSWORD)
        assertLoginOf(emailMember, email, PASSWORD)
        assertBody(sendTemporaryPassword(upperCase), 200, TEMPORARY_BODY)

        assertLoginOf(emailMember, email, recordingEmailSender.sentTemporaryPasswords.single().temporaryPassword)
        assertThat(passwordOf(google)).isNull()
    }

    @Test
    fun `존재만 보는 가입 확인은 다건이어도 지금처럼 가입용 코드 발송과 가입이 409 EM301이고 재설정용 코드 발송은 200이다`() {
        saveEmailAndGoogleMembers(email, email)
        val rows = memberRows()

        sendCode(email, SIGNUP).assertError(EMAIL_ALREADY_EXISTS)
        signup(email, NEW_PASSWORD).assertError(EMAIL_ALREADY_EXISTS)
        sendCode(email, PASSWORD_RESET).then().statusCode(200)

        assertThat(recordingEmailSender.sentCodes.map { it.to to it.purpose }).containsExactly(email to PASSWORD_RESET)
        assertThat(memberRows()).isEqualTo(rows)
    }

    @Test
    fun `악센트만 다른 주소의 회원은 함께 후보여도 이메일 로그인 대상이 아니다 (BUG-02)`() {
        val ascii = uniqueEmail("cafe")
        val accented = ascii.replaceFirst("cafe", "café")
        val accentedMember = saveEmailMember(accented, PASSWORD, "accented")
        saveSocialMember(SocialProvider.GOOGLE, GOOGLE_ID, ascii, "asciigoogle")
        assertCollationEqualButDistinct(ascii, accented)

        login(ascii, PASSWORD).assertError(INVALID_EMAIL_OR_PASSWORD)

        assertLoginOf(accentedMember, accented, PASSWORD)
    }

    @Test
    fun `악센트만 다른 주소의 EMAIL 회원이 있어도 재설정·임시 비밀번호는 요청 메일함의 회원만 바꾼다 (BUG-02)`() {
        val ascii = uniqueEmail("cafe")
        val accented = ascii.replaceFirst("cafe", "café")
        val accentedMember = saveEmailMember(accented, PASSWORD, "accented")
        val google = saveSocialMember(SocialProvider.GOOGLE, GOOGLE_ID, ascii, "asciigoogle")
        assertCollationEqualButDistinct(ascii, accented)

        assertBody(resetPassword(ascii, issuedResetCode(ascii), NEW_PASSWORD), 200, RESET_BODY)
        assertLoginOf(google, ascii, NEW_PASSWORD)
        assertBody(sendTemporaryPassword(ascii), 200, TEMPORARY_BODY)

        assertLoginOf(google, ascii, recordingEmailSender.sentTemporaryPasswords.single().temporaryPassword)
        assertThat(passwordOf(accentedMember)).isEqualTo(accentedMember.password)
    }

    @Test
    fun `전각 문자만 다른 두 EMAIL 회원이면 재설정·임시 비밀번호는 요청 메일함의 회원만 바꾼다 (BUG-02)`() {
        val ascii = uniqueEmail("cafe")
        val fullWidth = ascii.replaceFirst("c", "ｃ")
        val asciiMember = saveEmailMember(ascii, PASSWORD, "asciimail")
        val wideMember = saveEmailMember(fullWidth, SOCIAL_PASSWORD, "widemail")
        assertCollationEqualButDistinct(fullWidth, ascii)

        assertBody(resetPassword(fullWidth, issuedResetCode(fullWidth), NEW_PASSWORD), 200, RESET_BODY)
        assertLoginOf(wideMember, fullWidth, NEW_PASSWORD)
        assertBody(sendTemporaryPassword(fullWidth), 200, TEMPORARY_BODY)

        assertLoginOf(wideMember, fullWidth, recordingEmailSender.sentTemporaryPasswords.single().temporaryPassword)
        assertThat(passwordOf(asciiMember)).isEqualTo(asciiMember.password)
    }

    @Test
    fun `후보가 여럿인데 요청 메일함의 회원이 없으면 지금 다건처럼 500 C402이고 재설정 코드는 폐기된다 (BUG-02)`() {
        val ascii = uniqueEmail("cafe")
        saveCandidatesOutsideMailbox(ascii)
        val rows = memberRows()
        val code = issuedResetCode(ascii)

        login(ascii, PASSWORD).assertError(CommonErrorCode.INTERNAL_SERVER_ERROR)
        sendTemporaryPassword(ascii).assertError(CommonErrorCode.INTERNAL_SERVER_ERROR)
        resetPassword(ascii, code, NEW_PASSWORD).assertError(CommonErrorCode.INTERNAL_SERVER_ERROR)

        resetPassword(ascii, code, NEW_PASSWORD).assertError(VERIFICATION_CODE_EXPIRED)
        assertThat(recordingEmailSender.sentTemporaryPasswords).isEmpty()
        assertThat(memberRows()).isEqualTo(rows)
    }

    @Test
    fun `요청 메일함의 회원이 없는 다건이면 73자 새 비밀번호 재설정도 500 C402이고 코드는 폐기된다 (BUG-02)`() {
        val ascii = uniqueEmail("cafe")
        saveCandidatesOutsideMailbox(ascii)
        val rows = memberRows()
        val code = issuedResetCode(ascii)

        resetPassword(ascii, code, PASSWORD_73).assertError(CommonErrorCode.INTERNAL_SERVER_ERROR)

        resetPassword(ascii, code, NEW_PASSWORD).assertError(VERIFICATION_CODE_EXPIRED)
        assertThat(memberRows()).isEqualTo(rows)
    }

    @Test
    fun `후보가 한 명이면 지금처럼 DB 콜레이션 비교라 악센트만 다른 주소로 요청해도 그 회원으로 로그인한다 (BUG-02)`() {
        val ascii = uniqueEmail("cafe")
        val accentedMember = saveEmailMember(ascii.replaceFirst("cafe", "café"), PASSWORD, "accented")

        assertLoginOf(accentedMember, ascii, PASSWORD)
    }

    private fun saveCandidatesOutsideMailbox(ascii: String) {
        val accented = ascii.replaceFirst("cafe", "café")
        saveEmailMember(accented, PASSWORD, "accented")
        saveSocialMember(SocialProvider.GOOGLE, GOOGLE_ID, ascii.replaceFirst("cafe", "cafè"), "grave")
        assertCollationEqualButDistinct(ascii, accented)
    }

    private fun saveEmailMember(email: String, password: String, memberId: String): MemberJpaEntity =
        createAndSaveEmailMember(email, passwordEncoder.encode(password)!!, memberId = memberId)

    private fun assertCollationEqualButDistinct(requested: String, other: String) {
        assertThat(requested.lowercase(Locale.ROOT)).isNotEqualTo(other.lowercase(Locale.ROOT))
        assertThat(jdbcTemplate.queryForObject(EQUAL_UNDER_PRODUCTION_COLLATION, Int::class.java, requested, other))
            .isEqualTo(1)
        assertThat(jdbcTemplate.queryForObject(MEMBERS_WITH_EMAIL, Long::class.java, requested)).isEqualTo(2L)
    }

    private fun saveEmailAndGoogleMembers(
        emailMemberEmail: String,
        googleMemberEmail: String
    ): Pair<MemberJpaEntity, MemberJpaEntity> {
        createAndSaveEmailMember(uniqueEmail("duplicate-decoy"), passwordEncoder.encode(PASSWORD)!!)
        val emailMember = createAndSaveEmailMember(
            emailMemberEmail, passwordEncoder.encode(PASSWORD)!!, memberId = "dupemail", nickname = "이메일회원"
        )
        val google = saveSocialMember(SocialProvider.GOOGLE, GOOGLE_ID, googleMemberEmail, "dupgoogle")
        return emailMember to google
    }

    private fun saveSocialMember(
        provider: SocialProvider,
        socialId: String,
        email: String,
        memberId: String
    ): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = email, socialId = socialId, provider = provider)

    private fun storePassword(member: MemberJpaEntity, password: String) {
        jdbcTemplate.update("UPDATE member SET password = ? WHERE id = ?", passwordEncoder.encode(password), member.id)
    }

    private fun issuedResetCode(target: String): String {
        sendCode(target, PASSWORD_RESET).then().statusCode(200)
        return recordingEmailSender.sentCodes.last { it.to == target && it.purpose == PASSWORD_RESET }.code
    }

    private fun assertLoginOf(member: MemberJpaEntity, requestEmail: String, password: String) {
        val accessToken = login(requestEmail, password).then()
            .statusCode(200)
            .body("message", equalTo("로그인 성공"))
            .body("data.isExistingUser", equalTo(true))
            .body("data.member.email", equalTo(requestEmail))
            .body("data.member.memberId", equalTo(member.memberId))
            .extract().path<String>("data.accessToken")
        assertThat(tokenProvider.getMemberIdFromToken(accessToken)).isEqualTo(member.id)
    }

    private fun passwordOf(member: MemberJpaEntity): String? =
        memberJpaRepository.findById(member.id).orElseThrow().password

    private fun memberRows(): List<List<Any?>> = memberJpaRepository.findAll().sortedBy { it.id }.map {
        listOf(it.id, it.provider, it.socialId, it.email, it.password, it.memberId, it.nickname, it.updatedAt)
    }

    private fun assertBody(response: Response, status: Int, body: String) {
        assertThat(response.statusCode).isEqualTo(status)
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(body)
    }

    companion object {
        private const val PASSWORD = "password123!"
        private const val NEW_PASSWORD = "newPassword123!"
        private const val SOCIAL_PASSWORD = "socialPassword123!"
        private val PASSWORD_73 = "Aa1!" + "a".repeat(69)
        private const val KAKAO_ID = "kakao-dup-41"
        private const val GOOGLE_ID = "google-duplicate-email-91"
        private const val RESET_BODY = """{"message":"비밀번호가 재설정되었습니다","data":{}}"""
        private const val TEMPORARY_BODY = """{"message":"임시 비밀번호가 발송되었습니다","data":{}}"""
        private const val EQUAL_UNDER_PRODUCTION_COLLATION =
            "SELECT CONVERT(? USING utf8mb4) COLLATE utf8mb4_unicode_ci = " +
                "CONVERT(? USING utf8mb4) COLLATE utf8mb4_unicode_ci"
        private const val MEMBERS_WITH_EMAIL = "SELECT COUNT(*) FROM member WHERE email = ?"
    }
}
