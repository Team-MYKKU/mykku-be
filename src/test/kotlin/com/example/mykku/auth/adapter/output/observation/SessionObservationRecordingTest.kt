package com.example.mykku.auth.adapter.output.observation

import com.example.mykku.auth.adapter.input.web.SessionApi
import com.example.mykku.auth.adapter.input.web.SessionApi.IssuedTokens
import com.example.mykku.auth.application.dto.CredentialChange
import com.example.mykku.auth.application.port.output.SessionObservationPort
import com.example.mykku.common.observation.SessionObservationTestSupport
import com.example.mykku.email.adapter.input.web.EmailAuthApi
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.redisson.client.codec.StringCodec
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.task.TaskExecutor
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList

@DisplayName("세션 관측 기록(켬) - 토큰 해시를 패밀리로 기록하고 갱신 때 재사용·로그아웃·자격 증명 변경·최대 수명을 로그로만 남긴다 (SEC-09 ③)")
class SessionObservationRecordingTest : SessionObservationTestSupport() {

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var sessionObservationPort: SessionObservationPort

    @Test
    fun `이메일 가입과 로그인은 액세스·리프레시 토큰 해시를 각 만료 TTL로 같은 패밀리에 기록하고 패밀리는 회원·시작 시각·현재 리프레시 해시를 가진다`() {
        val signedUp = emailSignup()
        awaitNextSecond()
        val loggedIn = emailLogin()
        val memberPk = memberJpaRepository.findByEmail(email)!!.id

        assertRecorded(signedUp, memberPk)
        assertRecorded(loggedIn, memberPk)
        assertThat(familyOf(loggedIn.refresh)).isNotEqualTo(familyOf(signedUp.refresh))
    }

    @Test
    fun `갱신하면 새 토큰을 같은 패밀리로 기록하고 회전된 이전 리프레시 토큰을 다시 쓰면 200이며 재사용 WARN만 남긴다`() {
        val member = emailMember()
        val first = emailLogin()
        awaitNextSecond()

        val started = System.currentTimeMillis()
        val logs = observationLogs { refreshTwiceWithFirst(first) }
        val elapsed = System.currentTimeMillis() - started

        val family = familyOf(first.refresh)!!
        assertThat(logs.info).isEmpty()
        assertThat(logs.warn).singleElement().asString()
            .contains("회전된 리프레시 토큰", "memberPk=${member.id}", "family=${family.take(8)}", "userAgent=$REUSING_AGENT")
        assertThat(numberField(logs.warn.single(), SINCE_ROTATION)).isBetween(0L, elapsed)
        assertNoTokenOrHash(logs.warn, first)
    }

    @Test
    fun `같은 초에 두 번 로그인해 같은 토큰이 두 세션에 나가면 그 토큰의 갱신은 어느 세션 것인지 정하지 않고 재사용 WARN 없이 INFO만 남긴다`() {
        emailMember()
        val (first, second) = sameSecondLogins()

        val logs = observationLogs {
            refreshed(first.refresh)
            SessionApi.refresh(second.refresh, mapOf("User-Agent" to REUSING_AGENT)).then().statusCode(200)
        }

        assertThat(familyOf(first.refresh)).isEqualTo(SessionObservationKeys.AMBIGUOUS_FAMILY)
        assertThat(logs.warn).isEmpty()
        assertThat(logs.info).hasSize(2).allSatisfy { assertThat(it).contains("여러 세션으로 발급") }
    }

    @Test
    fun `회전된 토큰 재사용 WARN은 패밀리의 마지막 회전 뒤 경과 시간을 남겨 동시 갱신 경합과 오래전 회전한 토큰의 재사용을 나눠 볼 수 있다`() {
        emailMember()
        val first = emailLogin()
        awaitNextSecond()
        refreshed(first.refresh)
        rotatedAgo(familyOf(first.refresh)!!, ROTATED_LONG_AGO)

        val logs = observationLogs { SessionApi.refresh(first.refresh).then().statusCode(200) }

        val warning = logs.warn.single()
        assertThat(numberField(warning, SINCE_ROTATION))
            .isBetween(ROTATED_LONG_AGO.toMillis(), ROTATED_LONG_AGO.plusMinutes(1).toMillis())
        assertThat(numberField(warning, SESSION_AGE)).isLessThan(ROTATED_LONG_AGO.seconds)
    }

    @Test
    fun `로그아웃한 세션의 리프레시 토큰으로 갱신하면 200이고 로그아웃 뒤 갱신 WARN을 남긴다`() {
        emailMember()
        val issued = emailLogin()

        val logs = observationLogs {
            SessionApi.logout(issued.access, DEVICE_ID).then().statusCode(200)
            awaitObservationIdle()
            assertThat(familyHash(familyOf(issued.refresh)!!)).containsKey("loggedOutAt")
            SessionApi.refresh(issued.refresh).then().statusCode(200)
        }

        assertThat(logs.warn).singleElement().asString().contains("로그아웃한 세션")
    }

    @Test
    fun `비밀번호를 바꾸면 그 전에 시작한 다른 세션의 갱신만 자격 증명 변경 WARN을 남긴다`() {
        emailMember()
        val changer = emailLogin()
        awaitNextSecond()
        val other = emailLogin()

        val logs = observationLogs {
            SessionApi.changePassword(changer.access, OLD_PASSWORD, NEW_PASSWORD).then().statusCode(200)
            awaitObservationIdle()
            awaitNextSecond()
            SessionApi.refresh(changer.refresh).then().statusCode(200)
            SessionApi.refresh(other.refresh).then().statusCode(200)
        }

        assertThat(logs.warn).singleElement().asString()
            .contains("change=PASSWORD_CHANGE", "family=${familyOf(other.refresh)!!.take(8)}")
    }

    @ParameterizedTest(name = "자격 증명 변경 - {0}")
    @EnumSource(value = CredentialChange::class, names = ["PASSWORD_RESET", "TEMPORARY_PASSWORD"])
    fun `재설정이나 임시 비밀번호 뒤 그 전에 시작한 세션의 갱신은 200이고 자격 증명 변경 WARN을 남긴다`(
        change: CredentialChange
    ) {
        emailMember()
        val issued = emailLogin()

        val logs = observationLogs {
            changeWithoutSession(change)
            awaitObservationIdle()
            SessionApi.refresh(issued.refresh).then().statusCode(200)
        }

        assertThat(logs.warn).singleElement().asString().contains("change=${change.name}")
    }

    @Test
    fun `가정한 최대 수명을 넘긴 세션의 갱신은 200이고 최대 수명 WARN을 남긴다`() {
        emailMember()
        val issued = emailLogin()
        startedDaysAgo(familyOf(issued.refresh)!!, OVER_MAX_AGE_DAYS)

        val logs = observationLogs { SessionApi.refresh(issued.refresh).then().statusCode(200) }

        assertThat(logs.warn).singleElement().asString()
            .contains("최대 세션 수명", "sessionAgeSeconds=$OVER_MAX_AGE_SECONDS_PREFIX")
    }

    @Test
    fun `기록이 없는 리프레시 토큰으로 갱신하면 200이고 새 패밀리로 기록하며 그 토큰을 다시 쓰면 재사용 WARN을 남긴다`() {
        val member = emailMember()
        val unrecorded = jwtTestTokens.refresh(member.id)
        awaitNextSecond()

        val logs = observationLogs { refreshTwiceWithFirst(IssuedTokens("", unrecorded)) }

        assertThat(familyOf(unrecorded)).isNotNull()
        assertThat(logs.info).singleElement().asString().contains("관측 기록이 없는")
        assertThat(logs.warn).singleElement().asString().contains("회전된 리프레시 토큰")
    }

    @Test
    fun `24시간 창 기록 수가 상한을 넘으면 그 뒤 세션은 기록하지 않고 상한 WARN은 한 번만 남긴다`() {
        observationProperties.dailyRecordLimit = RECORD_LIMIT

        val logs = observationLogs { repeat(SESSIONS) { loginNewMember(it) } }

        assertThat(keysMatching("auth:session-observe:family:*")).hasSize(RECORD_LIMIT.toInt())
        assertThat(stringValue("auth:session-observe:records")).isEqualTo("$SESSIONS")
        assertThat(logs.warn).singleElement().asString().contains("상한", "limit=$RECORD_LIMIT")
    }

    @Test
    fun `롤백된 트랜잭션 안에서 발행한 세션 관측 이벤트는 관측 작업도 기록도 남기지 않는다`() {
        val member = emailMember()
        val tokens = IssuedTokens(jwtTestTokens.access(member.id), jwtTestTokens.refresh(member.id))

        TransactionTemplate(transactionManager).executeWithoutResult { status ->
            sessionObservationPort.sessionStarted(member.id, tokens.access, tokens.refresh)
            status.setRollbackOnly()
        }

        awaitObservationIdle()
        assertThat(observationTasks.submitted).isZero()
        assertThat(observationKeys()).isEmpty()
    }

    @Test
    fun `커밋 직전에 실패해 롤백된 트랜잭션에서 발행한 세션 관측 이벤트도 관측 작업과 기록을 남기지 않는다`() {
        val member = emailMember()
        val tokens = IssuedTokens(jwtTestTokens.access(member.id), jwtTestTokens.refresh(member.id))

        assertThrows<IllegalStateException> {
            TransactionTemplate(transactionManager).executeWithoutResult {
                sessionObservationPort.sessionStarted(member.id, tokens.access, tokens.refresh)
                TransactionSynchronizationManager.registerSynchronization(FailingBeforeCommit)
            }
        }

        awaitObservationIdle()
        assertThat(observationTasks.submitted).isZero()
        assertThat(observationKeys()).isEmpty()
    }

    @Test
    fun `관측 작업이 늦게 처리돼도 세션 시작 시각은 실행기 처리 시각이 아니라 요청 트랜잭션 안의 발행 시각이다`() {
        emailMember()
        val held = HeldTasks()
        val requestedAt = System.currentTimeMillis()
        val issued = withObservationExecutor(held) { loginTokens() }
        val respondedAt = System.currentTimeMillis()
        await().atMost(Duration.ofSeconds(3)).until { System.currentTimeMillis() - respondedAt > PROCESSING_DELAY_MS }

        held.releaseTo(observationTasks)
        awaitObservationIdle()

        val startedAt = familyHash(familyOf(issued.refresh)!!).getValue("startedAt").toLong()
        assertThat(startedAt).isBetween(requestedAt, respondedAt)
    }

    @Test
    fun `관측 키와 값에는 토큰 원문이 없고 모든 관측 키에 TTL이 있다`() {
        emailMember()
        val issued = emailLogin()
        awaitNextSecond()
        val rotated = refreshed(issued.refresh)
        SessionApi.logout(rotated.access, DEVICE_ID).then().statusCode(200)
        awaitObservationIdle()

        assertThat(observationKeys()).hasSizeGreaterThanOrEqualTo(MIN_KEYS_AFTER_REFRESH)
        assertThat(observationKeys()).allSatisfy { assertThat(ttlMillis(it)).isPositive() }
        assertNoRawToken(observationKeys() + observationValues(), listOf(issued, rotated))
    }

    private fun sameSecondLogins(): Pair<IssuedTokens, IssuedTokens> {
        repeat(SAME_SECOND_TRIES) {
            awaitNextSecond()
            val first = emailLogin()
            val second = emailLogin()
            if (first.refresh == second.refresh) {
                return first to second
            }
        }
        throw IllegalStateException("같은 초 안에 두 번 로그인하지 못했습니다")
    }

    private fun loginTokens(): IssuedTokens =
        SessionApi.tokensOf(EmailAuthApi.login(email, OLD_PASSWORD).then().statusCode(200).extract().response())

    private fun refreshTwiceWithFirst(first: IssuedTokens) {
        val rotated = refreshed(first.refresh)
        awaitObservationIdle()
        assertThat(rotated.refresh).isNotEqualTo(first.refresh)
        assertThat(familyOf(rotated.refresh)).isEqualTo(familyOf(first.refresh))
        SessionApi.refresh(first.refresh, mapOf("User-Agent" to REUSING_AGENT)).then().statusCode(200)
    }

    private fun changeWithoutSession(change: CredentialChange) {
        if (change == CredentialChange.TEMPORARY_PASSWORD) {
            EmailAuthApi.sendTemporaryPassword(email).then().statusCode(200)
            return
        }
        EmailAuthApi.sendCode(email, PASSWORD_RESET).then().statusCode(200)
        val code = recordingEmailSender.sentCodes.single().code
        EmailAuthApi.resetPassword(email, code, NEW_PASSWORD).then().statusCode(200)
    }

    private fun loginNewMember(index: Int) {
        val address = EmailAuthApi.uniqueEmail("record-limit-$index")
        emailMember(address)
        emailLogin(address)
        awaitObservationIdle()
    }

    private fun rotatedAgo(family: String, ago: Duration) {
        val rotatedAt = System.currentTimeMillis() - ago.toMillis()
        redissonClient.getMap<String, String>(familyKey(family), StringCodec.INSTANCE).put("rotatedAt", "$rotatedAt")
    }

    private fun numberField(warning: String, name: String): Long =
        Regex("$name=(\\d+)").find(warning)!!.groupValues[1].toLong()

    private fun startedDaysAgo(family: String, days: Long) {
        val startedAt = System.currentTimeMillis() - Duration.ofDays(days).toMillis()
        redissonClient.getMap<String, String>(familyKey(family), StringCodec.INSTANCE).put("startedAt", "$startedAt")
    }

    private fun assertRecorded(tokens: IssuedTokens, memberPk: Long) {
        val family = familyOf(tokens.access)!!
        assertThat(familyOf(tokens.refresh)).isEqualTo(family)
        assertTtlNear(tokenKey(tokens.access), jwtProperties.accessTokenExpiration)
        assertTtlNear(tokenKey(tokens.refresh), jwtProperties.refreshTokenExpiration)
        assertTtlNear(familyKey(family), jwtProperties.refreshTokenExpiration)
        assertThat(familyHash(family)).containsOnlyKeys("member", "startedAt", "refresh")
            .containsEntry("member", "$memberPk")
            .containsEntry("refresh", sha256(tokens.refresh))
    }

    private fun assertTtlNear(key: String, expirationMillis: Long) {
        assertThat(ttlMillis(key))
            .isGreaterThan(expirationMillis - TTL_SLACK_MILLIS)
            .isLessThanOrEqualTo(expirationMillis)
    }

    private fun observationValues(): List<String> = observationKeys().flatMap { key ->
        when (redissonClient.keys.getType(key).name) {
            "MAP" -> redissonClient.getMap<String, String>(key, StringCodec.INSTANCE).readAllMap().values.toList()
            else -> listOfNotNull(stringValue(key))
        }
    }

    private fun assertNoTokenOrHash(texts: List<String>, tokens: IssuedTokens) {
        val secrets = listOf(tokens.access, tokens.refresh).flatMap { listOf(it, sha256(it)) }
        assertThat(texts).allSatisfy { text -> assertThat(text).doesNotContain(secrets) }
    }

    private fun assertNoRawToken(texts: List<String>, sessions: List<IssuedTokens>) {
        val tokens = sessions.flatMap { listOf(it.access, it.refresh) }
        assertThat(texts).allSatisfy { text -> assertThat(text).doesNotContain(tokens) }
    }

    private object FailingBeforeCommit : TransactionSynchronization {
        override fun beforeCommit(readOnly: Boolean) {
            throw IllegalStateException(COMMIT_FAILURE)
        }
    }

    private class HeldTasks : TaskExecutor {
        private val held = CopyOnWriteArrayList<Runnable>()

        override fun execute(task: Runnable) {
            held.add(task)
        }

        fun releaseTo(executor: TaskExecutor) {
            held.forEach(executor::execute)
        }
    }

    private companion object {
        const val COMMIT_FAILURE = "커밋 직전 동기화 실패 주입"
        const val PROCESSING_DELAY_MS = 200L
        const val REUSING_AGENT = "mykku-reuse-agent/1.0"
        const val SAME_SECOND_TRIES = 3
        val ROTATED_LONG_AGO: Duration = Duration.ofHours(1)
        const val SINCE_ROTATION = "sinceRotationMillis"
        const val SESSION_AGE = "sessionAgeSeconds"
        const val OVER_MAX_AGE_DAYS = 31L
        const val RECORD_LIMIT = 2L
        const val SESSIONS = 4
        const val TTL_SLACK_MILLIS = 60_000L
        val OVER_MAX_AGE_SECONDS_PREFIX = Duration.ofDays(OVER_MAX_AGE_DAYS).seconds / 1_000
        const val MIN_KEYS_AFTER_REFRESH = 6
    }
}
