package com.example.mykku.auth.adapter.output.observation

import ch.qos.logback.classic.Level
import com.example.mykku.auth.adapter.input.web.SessionApi
import com.example.mykku.common.observation.AuthObservationTasks
import com.example.mykku.common.observation.SessionObservationTestSupport
import com.example.mykku.common.redis.LimitRedisClient
import com.example.mykku.config.AuthObservationAsyncConfig
import com.example.mykku.email.adapter.input.web.EmailAuthApi
import com.example.mykku.util.ExecutorDrain
import com.example.mykku.util.LogCapture
import com.example.mykku.util.SilentTcpServer
import com.example.mykku.util.UnavailableRedis
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.core.task.TaskExecutor
import org.springframework.core.task.TaskRejectedException
import org.springframework.transaction.support.TransactionSynchronizationUtils
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@DisplayName("세션 관측 기록(켬) 장애 주입 - Redis 연결 거부·무응답, 실행기 포화·예외에도 모든 경로 응답과 응답 시간이 그대로 (SEC-09 ③)")
class SessionObservationFailureTest : SessionObservationTestSupport() {

    @Test
    fun `세션 관측 이벤트는 가입·로그인·갱신·로그아웃·비밀번호 변경·재설정·임시 비밀번호의 실제 트랜잭션 안에서 발행된다`() {
        val publishes = recordingPublishes { runSessionFlows() }

        assertThat(publishes.map { it.event }).containsExactly(
            "SessionStarted", "SessionStarted", "SessionRefreshed", "SessionLoggedOut",
            "CredentialChanged", "CredentialChanged", "CredentialChanged"
        )
        assertThat(publishes).allSatisfy { assertThat(it.inTransaction).isTrue() }
    }

    @Test
    fun `전용 Redis가 연결을 거부해도 모든 인증 경로 응답이 같고 관측 키 없이 마스킹된 WARN만 남는다`() {
        val warnings = LogCapture(LimitRedisClient::class.java).use { logs ->
            val refused = UnavailableRedis.client(UnavailableRedis.closedPortAddress(), SHORT_TIMEOUT)
            withLimitRedis(refused) { runSessionFlows() }
            logs.messages(Level.WARN)
        }

        assertThat(observationKeys()).isEmpty()
        assertThat(warnings).isNotEmpty().allSatisfy { assertThat(it).doesNotContain(email, "auth:session-observe:") }
    }

    @Test
    fun `전용 Redis가 응답하지 않아도 가입·로그인·갱신·로그아웃·비밀번호 변경은 빨리 끝나 요청 스레드에서 한도용 Redis를 부르지 않고 재설정·임시 비밀번호는 한도 예산 안에 끝난다`() {
        val callers = CopyOnWriteArrayList<String>()
        SilentTcpServer().use { server ->
            withLimitRedis(recordingCallers(UnavailableRedis.client(server.redisAddress, SILENT_TIMEOUT), callers)) {
                assertSessionFlowsStayOffRequestThread(callers)
                resetThenIssueTemporaryPassword(BUDGET.plus(SLACK))
                awaitObservationIdle()
            }
        }
    }

    @Test
    fun `관측 실행기가 가득 차도 모든 인증 경로 응답이 같고 버린 작업마다 WARN만 남으며 커밋 뒤 예외 로그가 없다`() {
        val release = CountDownLatch(1)
        val saturated = AuthObservationAsyncConfig.observationExecutor(1, 1).apply { initialize() }
        try {
            saturated.execute { release.await(GATE_SECONDS, TimeUnit.SECONDS) }
            saturated.execute(NOTHING)
            val (discards, spring) = flowsCapturing(AuthObservationAsyncConfig::class.java, saturated)
            assertThat(discards).hasSize(SUBMISSIONS).allSatisfy { assertThat(it).contains("버립니다") }
            assertThat(spring).isEmpty()
        } finally {
            ExecutorDrain.releaseAndShutdown(saturated, release, Duration.ofSeconds(GATE_SECONDS))
        }
        assertThat(observationKeys()).isEmpty()
    }

    @Test
    fun `관측 실행기가 작업을 받지 않고 예외를 던져도 모든 인증 경로 응답이 같고 WARN만 남으며 커밋 뒤 예외 로그가 없다`() {
        val rejecting = TaskExecutor { throw TaskRejectedException("관측 실행기 거부 주입") }

        val (warnings, spring) = flowsCapturing(AuthObservationTasks::class.java, rejecting)

        assertThat(warnings).hasSize(SUBMISSIONS).allSatisfy { assertThat(it).contains("cause=TaskRejectedException") }
        assertThat(spring).isEmpty()
        assertThat(observationKeys()).isEmpty()
    }

    private fun assertSessionFlowsStayOffRequestThread(callers: MutableList<String>) {
        quickly { EmailAuthApi.signup(email, OLD_PASSWORD) }
        val issued = SessionApi.tokensOf(quickly { EmailAuthApi.login(email, OLD_PASSWORD) })
        val rotated = SessionApi.tokensOf(quickly { SessionApi.refresh(issued.refresh) })
        quickly { SessionApi.logout(rotated.access, DEVICE_ID) }
        quickly { SessionApi.changePassword(rotated.access, OLD_PASSWORD, NEW_PASSWORD) }
        awaitObservationIdle()
        assertThat(callers.toList()).isNotEmpty().allSatisfy { assertThat(it).startsWith(OBSERVATION_THREAD_PREFIX) }
    }

    private fun quickly(call: () -> Response): Response {
        val started = System.nanoTime()
        val response = call()
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(SLACK)
        response.then().statusCode(200)
        return response
    }

    private fun flowsCapturing(warnSource: Class<*>, executor: TaskExecutor): Pair<List<String>, List<String>> {
        val warnings = LogCapture(warnSource)
        val spring = LogCapture(TransactionSynchronizationUtils::class.java)
        try {
            withObservationExecutor(executor) { runSessionFlows() }
            return warnings.messages(Level.WARN) to spring.messages(Level.ERROR)
        } finally {
            warnings.close()
            spring.close()
        }
    }

    private companion object {
        const val GATE_SECONDS = 30L
        const val SUBMISSIONS = 8
        val NOTHING = Runnable { }
    }
}
