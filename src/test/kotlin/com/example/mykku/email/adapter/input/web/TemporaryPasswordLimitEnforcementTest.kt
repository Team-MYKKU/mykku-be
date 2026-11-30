package com.example.mykku.email.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.email.EmailAuthService
import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendTemporaryPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.exception.EmailAuthErrorCode.EMAIL_SEND_FAILED
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Duration

@DisplayName("승인된 동작(D6 강제 모드 켬) - 임시 비밀번호 계정(회원 PK) 10분 3번·24시간 5번, 넘으면 같은 200에 비밀번호·메일 그대로 (SEC-04·SEC-05)")
class TemporaryPasswordLimitEnforcementTest : EmailAuthLimitControllerTestSupport() {

    override val enforced = true

    private val email = uniqueEmail("temp-enforce")

    @Test
    fun `10분 안에 3번까지 발급되고 4번째는 같은 200 본문이지만 비밀번호 해시·메일이 그대로이고 감사 로그가 없다`() {
        val member = saveMember()
        repeat(PER_TEN_MINUTES) { issue() }
        val hashBefore = storedPassword(member)

        val audits = LogCapture(EmailAuthService::class.java).use { logs ->
            assertBody(record(sendTemporaryPassword(email)), 200, TEMPORARY_BODY)
            logs.messages(Level.INFO)
        }

        assertThat(audits).isEmpty()
        assertThat(storedPassword(member)).isEqualTo(hashBefore)
        assertThat(sentPasswords()).hasSize(PER_TEN_MINUTES)
        record(login(email, sentPasswords().last())).then().statusCode(200)
    }

    @Test
    fun `10분이 지난 발급은 10분 한도에서 빠지지만 24시간 5번을 넘기면 발급하지 않는다`() {
        val member = saveMember()
        seedReservations(member, *OUTSIDE_TEN_MINUTES)

        issue()
        assertBody(record(sendTemporaryPassword(email)), 200, TEMPORARY_BODY)

        assertThat(sentPasswords()).hasSize(1)
        assertThat(reservedEntries(member)).hasSize(PER_DAY)
    }

    @Test
    fun `24시간이 지난 발급 기록은 지워져 한도에 들어가지 않는다`() {
        val member = saveMember()
        seedReservations(member, *Array(PER_DAY) { Duration.ofHours(25).plusMinutes(it.toLong()) })

        issue()

        assertThat(reservedEntries(member)).hasSize(1)
        assertThat(ttlMillis(reservationKey(member))).isPositive()
    }

    @Test
    fun `발송 실패(500 EM401)와 저장 실패(500 C402)는 한도를 쓰지 않아 그 뒤에도 3번 발급된다`() {
        val member = saveMember()
        recordingEmailSender.failNext()
        record(sendTemporaryPassword(email)).assertError(EMAIL_SEND_FAILED)
        withFailingMemberSave {
            record(sendTemporaryPassword(email)).assertError(CommonErrorCode.INTERNAL_SERVER_ERROR)
        }
        val sentBeforeIssues = sentPasswords().size

        repeat(PER_TEN_MINUTES) { issue() }
        assertBody(record(sendTemporaryPassword(email)), 200, TEMPORARY_BODY)

        assertThat(sentPasswords()).hasSize(sentBeforeIssues + PER_TEN_MINUTES)
        assertThat(reservedEntries(member)).hasSize(PER_TEN_MINUTES)
    }

    @Test
    fun `메일 서버가 요청당 한도 예산보다 오래 걸린 뒤 실패해도(500 EM401) 한도를 쓰지 않아 그 뒤 3번째가 발급된다`() {
        val member = saveMember()
        repeat(PER_TEN_MINUTES - 1) { issue() }
        recordingEmailSender.failNextAfter(slowerThanBudget())
        record(sendTemporaryPassword(email)).assertError(EMAIL_SEND_FAILED)

        issue()

        assertThat(sentPasswords()).hasSize(PER_TEN_MINUTES)
        assertThat(reservedEntries(member)).hasSize(PER_TEN_MINUTES)
    }

    @Test
    fun `회원 조회가 요청당 한도 예산보다 오래 걸려도 계정 예약을 해 4번째 요청은 비밀번호·메일이 그대로다`() {
        val member = saveMember()
        repeat(PER_TEN_MINUTES) { issue() }
        val hashBefore = storedPassword(member)

        withSlowMemberLookup(slowerThanBudget()) {
            assertBody(record(sendTemporaryPassword(email)), 200, TEMPORARY_BODY)
        }

        assertThat(sentPasswords()).hasSize(PER_TEN_MINUTES)
        assertThat(storedPassword(member)).isEqualTo(hashBefore)
        assertThat(reservedEntries(member)).hasSize(PER_TEN_MINUTES)
    }

    @Test
    fun `대소문자·악센트만 다른 주소로 요청해도 같은 회원이면 같은 계정 한도를 쓰고 메일은 요청 주소로 간다`() {
        val stored = "zoe-${email.substringBefore('@')}@example.com"
        createAndSaveEmailMember(stored, passwordEncoder.encode(OLD_PASSWORD)!!)
        val variants = listOf(stored.uppercase(), stored.replaceFirst("zoe", "zoë"), stored)

        variants.forEach { assertBody(record(sendTemporaryPassword(it)), 200, TEMPORARY_BODY) }
        assertBody(record(sendTemporaryPassword(stored)), 200, TEMPORARY_BODY)

        assertThat(recordingEmailSender.sentTemporaryPasswords.map { it.to }).containsExactlyElementsOf(variants)
    }

    @Test
    fun `가장자리 ① - 제3자가 계정 한도를 먼저 쓰면 반복하지 않은 피해자 요청도 200이지만 메일이 없고 마지막으로 발송된 임시 비밀번호가 유효하다`() {
        saveMember()
        repeat(PER_TEN_MINUTES) { index -> issue(mapOf("X-Forwarded-For" to "203.0.113.${index + 1}")) }

        assertBody(record(sendTemporaryPassword(email, VICTIM)), 200, TEMPORARY_BODY)

        assertThat(sentPasswords()).hasSize(PER_TEN_MINUTES)
        record(login(email, sentPasswords().last())).then().statusCode(200)
    }

    @Test
    fun `가장자리 ④ - 한도를 채운 뒤 메일 서버가 장애여도 초과 요청은 500 EM401이 아니라 200이고 비밀번호가 그대로다`() {
        val member = saveMember()
        repeat(PER_TEN_MINUTES) { issue() }
        val hashBefore = storedPassword(member)
        recordingEmailSender.failNext()

        assertBody(record(sendTemporaryPassword(email)), 200, TEMPORARY_BODY)

        assertThat(recordingEmailSender.failurePending).isTrue()
        assertThat(storedPassword(member)).isEqualTo(hashBefore)
    }

    @Test
    fun `가입되지 않은 이메일은 한도와 관계없이 지금처럼 401 EM201이다`() {
        saveMember()
        repeat(PER_TEN_MINUTES) { issue() }

        record(sendTemporaryPassword(uniqueEmail("nobody"))).assertError(INVALID_EMAIL_OR_PASSWORD)
    }

    private fun issue(headers: Map<String, String> = emptyMap()) {
        assertBody(record(sendTemporaryPassword(email, headers)), 200, TEMPORARY_BODY)
    }

    private fun saveMember(): MemberJpaEntity = createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

    private fun sentPasswords(): List<String> = recordingEmailSender.sentTemporaryPasswords.map { it.temporaryPassword }

    private companion object {
        const val PER_TEN_MINUTES = 3
        const val PER_DAY = 5
        val VICTIM = mapOf("X-Forwarded-For" to "198.51.100.7")
        val OUTSIDE_TEN_MINUTES = arrayOf(
            Duration.ofMinutes(11),
            Duration.ofMinutes(12),
            Duration.ofMinutes(13),
            Duration.ofHours(23)
        )
    }
}
