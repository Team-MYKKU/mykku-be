package com.example.mykku.email.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.email.EmailAuthService
import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendTemporaryPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.exception.EmailAuthErrorCode.EMAIL_SEND_FAILED
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD
import com.example.mykku.email.limit.LimitDecisionLog
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.LogCapture
import com.example.mykku.util.SilentTcpServer
import com.example.mykku.util.UnavailableRedis
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Duration

@DisplayName("임시 비밀번호 계정 상한 관측 모드(기본값) - 예약·되돌림·감사 로그만 남기고 응답·발급은 지금과 같다 (SEC-04·SEC-05)")
class TemporaryPasswordLimitObservationControllerTest : EmailAuthLimitControllerTestSupport() {

    override val enforced = false

    private val email = uniqueEmail("temp-observe")

    @Test
    fun `발급마다 회원 PK 키의 정렬 집합에 요청별 항목이 쌓이고 24시간 TTL이 있으며 감사 로그에는 회원 PK와 마스킹 이메일만 남는다`() {
        val member = saveMember()

        val audits = LogCapture(EmailAuthService::class.java).use { logs ->
            repeat(2) { assertBody(record(sendTemporaryPassword(email)), 200, TEMPORARY_BODY) }
            logs.messages(Level.INFO)
        }

        assertThat(reservedEntries(member)).hasSize(2)
        assertThat(ttlMillis(reservationKey(member))).isBetween(DAY.minusMinutes(1).toMillis(), DAY.toMillis())
        assertThat(audits).hasSize(2).allSatisfy { message ->
            assertThat(message).contains("memberPk=${member.id}", "${email.first()}***@example.com")
            assertThat(message).doesNotContain(email, *sentPasswords().toTypedArray())
        }
    }

    @Test
    fun `관측 모드는 10분 3번을 넘겨도 6번 모두 비밀번호를 바꾸고 메일을 보내며 넘은 요청마다 한도 WARN만 남긴다`() {
        val member = saveMember()

        val warnings = LogCapture(LimitDecisionLog::class.java).use { logs ->
            repeat(REQUESTS) { assertBody(record(sendTemporaryPassword(email)), 200, TEMPORARY_BODY) }
            logs.messages(Level.WARN)
        }

        assertThat(sentPasswords()).hasSize(REQUESTS).doesNotHaveDuplicates()
        record(login(email, sentPasswords().last())).then().statusCode(200)
        assertThat(reservedEntries(member)).hasSize(PER_TEN_MINUTES)
        assertThat(warnings).hasSize(REQUESTS - PER_TEN_MINUTES)
            .allSatisfy { assertThat(it).contains("memberPk=${member.id}", "관측").doesNotContain(email) }
    }

    @Test
    fun `발송 실패(500 EM401)와 저장 실패(500 C402)는 롤백된 발급의 예약을 지운다`() {
        val member = saveMember()
        recordingEmailSender.failNext()

        record(sendTemporaryPassword(email)).assertError(EMAIL_SEND_FAILED)
        withFailingMemberSave {
            record(sendTemporaryPassword(email)).assertError(CommonErrorCode.INTERNAL_SERVER_ERROR)
        }

        assertThat(reservedEntries(member)).isEmpty()
        assertThat(storedPassword(member)).isEqualTo(member.password)
        record(login(email, OLD_PASSWORD)).then().statusCode(200)
    }

    @Test
    fun `메일 서버가 요청당 한도 예산보다 오래 걸린 뒤 실패해도(500 EM401) 롤백된 발급의 예약을 지운다`() {
        val member = saveMember()
        recordingEmailSender.failNextAfter(slowerThanBudget())

        record(sendTemporaryPassword(email)).assertError(EMAIL_SEND_FAILED)

        assertThat(reservedEntries(member)).isEmpty()
        assertThat(storedPassword(member)).isEqualTo(member.password)
    }

    @Test
    fun `가입되지 않은 이메일(401 EM201)은 예약 전에 끝나 한도 키를 만들지 않고 같은 이메일 회원 둘은 가장 작은 id 회원에만 예약한다`() {
        record(sendTemporaryPassword(email)).assertError(INVALID_EMAIL_OR_PASSWORD)
        assertThat(limitKeys()).isEmpty()
        val first = saveMember()
        saveMember()

        assertBody(record(sendTemporaryPassword(email)), 200, TEMPORARY_BODY)

        assertThat(limitKeys()).containsExactly(reservationKey(first))
        assertThat(reservedEntries(first)).hasSize(1)
        assertThat(sentPasswords()).hasSize(1)
    }

    @Test
    fun `한도용 Redis가 연결을 거부하면 지금처럼 200·401 EM201·500 EM401이고 새 500 C401이 없다`() {
        withLimitRedis(UnavailableRedis.client(UnavailableRedis.closedPortAddress(), SHORT_TIMEOUT)) {
            assertIssueFlowsUnchanged(Duration.ofSeconds(1))
        }
    }

    @Test
    fun `한도용 Redis가 응답하지 않아도 지금처럼 200·401 EM201·500 EM401이고 요청마다 한도 대기는 예산 1초 안에서 끝난다`() {
        SilentTcpServer().use { server ->
            withLimitRedis(UnavailableRedis.client(server.redisAddress, Duration.ofSeconds(30))) {
                assertIssueFlowsUnchanged(BUDGET.plus(SLACK))
            }
        }
    }

    private fun assertIssueFlowsUnchanged(maxElapsed: Duration) {
        val member = saveMember()
        timed(maxElapsed) { assertBody(record(sendTemporaryPassword(email)), 200, TEMPORARY_BODY) }
        record(login(email, sentPasswords().single())).then().statusCode(200)
        val nobody = uniqueEmail("nobody")
        timed(maxElapsed) { record(sendTemporaryPassword(nobody)).assertError(INVALID_EMAIL_OR_PASSWORD) }
        val issuedHash = storedPassword(member)
        recordingEmailSender.failNext()
        timed(maxElapsed) { record(sendTemporaryPassword(email)).assertError(EMAIL_SEND_FAILED) }
        assertThat(storedPassword(member)).isEqualTo(issuedHash)
    }

    private fun timed(maxElapsed: Duration, call: () -> Unit) {
        val started = System.nanoTime()
        call()
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(maxElapsed)
    }

    private fun saveMember(): MemberJpaEntity = createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

    private fun sentPasswords(): List<String> = recordingEmailSender.sentTemporaryPasswords.map { it.temporaryPassword }

    private companion object {
        const val REQUESTS = 6
        const val PER_TEN_MINUTES = 3
        val DAY: Duration = Duration.ofHours(24)
        val BUDGET: Duration = Duration.ofSeconds(1)
        val SLACK: Duration = Duration.ofSeconds(1)
        val SHORT_TIMEOUT: Duration = Duration.ofMillis(300)
    }
}
