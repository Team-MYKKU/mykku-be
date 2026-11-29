package com.example.mykku.common.redis

import ch.qos.logback.classic.Level
import com.example.mykku.util.LogCapture
import com.example.mykku.util.SilentTcpServer
import com.example.mykku.util.UnavailableRedis
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.redisson.api.RFuture
import org.redisson.api.RedissonClient
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@DisplayName("한도용 Redis 클라이언트 - 예산까지만 기다리고 실패하면 한도 없이 진행(fail-open)")
class LimitRedisClientTest {

    @Test
    fun `연결을 거부하는 Redis면 예외 없이 null이고 연산·대상·예외 클래스만 WARN으로 남긴다`() {
        val redisson = UnavailableRedis.client(UnavailableRedis.closedPortAddress(), SHORT_TIMEOUT)

        val (result, warnings) = awaitWithLogs(redisson, RedisCallBudget.of(ONE_SECOND)) { getSecret(it) }

        assertThat(result).isNull()
        assertThat(warnings).singleElement().asString()
            .contains(OPERATION, TARGET, "cause=", "이 연산의 결과 없이")
            .doesNotContain(SECRET_KEY, SECRET_EMAIL, NOT_LIMITED)
    }

    @Test
    fun `응답하지 않는 Redis면 명령 timeout이 길어도 남은 예산까지만 기다리고 null이다`() {
        SilentTcpServer().use { server ->
            val redisson = UnavailableRedis.client(server.redisAddress, LONG_TIMEOUT)

            val (result, warnings, elapsed) = awaitWithLogs(redisson, RedisCallBudget.of(ONE_SECOND)) { getSecret(it) }

            assertThat(result).isNull()
            assertThat(elapsed).isGreaterThanOrEqualTo(ONE_SECOND.minus(SLACK)).isLessThan(ONE_SECOND.plus(SLACK))
            assertThat(warnings).singleElement().asString().contains("cause=TimeoutException")
            assertThat(server.acceptedConnections).isPositive()
        }
    }

    @Test
    fun `응답하지 않는 Redis를 두 번 불러도 기다림 합계는 예산까지이고 예산을 다 쓴 두 번째는 부르지 않는다`() {
        SilentTcpServer().use { server ->
            val budget = RedisCallBudget.of(ONE_SECOND)

            val (warnings, elapsed) = awaitTwice(UnavailableRedis.client(server.redisAddress, LONG_TIMEOUT), budget)

            assertThat(elapsed).isLessThan(ONE_SECOND.plus(SLACK))
            assertThat(budget.remaining()).isZero()
            assertThat(warnings).hasSize(2)
            assertThat(warnings.last()).contains("예산", OPERATION, TARGET)
        }
    }

    @Test
    fun `예산은 Redis 응답을 기다린 시간만 쓰고 SMTP·DB처럼 호출 밖에서 흐른 시간은 쓰지 않는다`() {
        val budget = RedisCallBudget.of(ONE_SECOND)
        val client = LimitRedisClient(mock(RedissonClient::class.java))

        assertThat(client.await(budget, OPERATION, TARGET) { completesAfter(SHORT_WAIT) }).isEqualTo(VALUE)
        spendTimeOutsideRedis(ONE_SECOND)
        val afterOutsideWork = client.await(budget, OPERATION, TARGET) { completesAfter(SHORT_WAIT) }

        assertThat(afterOutsideWork).isEqualTo(VALUE)
        assertThat(budget.remaining()).isPositive().isLessThanOrEqualTo(ONE_SECOND.minus(SHORT_WAIT.multipliedBy(2)))
    }

    @Test
    fun `예산을 다 쓴 요청은 Redis를 부르지 않고 null이며 WARN을 남긴다`() {
        val redisson = UnavailableRedis.client(UnavailableRedis.closedPortAddress(), SHORT_TIMEOUT)
        val called = AtomicBoolean(false)

        val (result, warnings) = awaitWithLogs(redisson, RedisCallBudget.of(Duration.ZERO)) {
            called.set(true)
            getSecret(it)
        }

        assertThat(result).isNull()
        assertThat(called).isFalse()
        assertThat(warnings).singleElement().asString()
            .contains("Redis 대기 합계 예산", "이 연산을 건너뛰고", OPERATION, TARGET)
            .doesNotContain(NOT_LIMITED)
    }

    @Test
    fun `명령을 만들다 예외가 나도 삼키고 예외 메시지는 남기지 않는다`() {
        val redisson = UnavailableRedis.client(UnavailableRedis.closedPortAddress(), SHORT_TIMEOUT)

        val (result, warnings) = awaitWithLogs<String>(redisson, RedisCallBudget.of(ONE_SECOND)) {
            throw IllegalStateException("key=$SECRET_KEY email=$SECRET_EMAIL")
        }

        assertThat(result).isNull()
        assertThat(warnings).singleElement().asString()
            .contains("cause=IllegalStateException")
            .doesNotContain(SECRET_KEY, SECRET_EMAIL)
    }

    private fun <T> awaitWithLogs(
        redisson: RedissonClient,
        budget: RedisCallBudget,
        command: (RedissonClient) -> RFuture<T>
    ): Triple<T?, List<String>, Duration> = LogCapture(LimitRedisClient::class.java).use { logs ->
        try {
            val started = System.nanoTime()
            val result = LimitRedisClient(redisson).await(budget, OPERATION, TARGET, command)
            Triple(result, logs.messages(Level.WARN), Duration.ofNanos(System.nanoTime() - started))
        } finally {
            UnavailableRedis.shutdown(redisson)
        }
    }

    private fun awaitTwice(redisson: RedissonClient, budget: RedisCallBudget): Pair<List<String>, Duration> =
        LogCapture(LimitRedisClient::class.java).use { logs ->
            try {
                val client = LimitRedisClient(redisson)
                val started = System.nanoTime()
                repeat(2) { assertThat(client.await(budget, OPERATION, TARGET) { getSecret(it) }).isNull() }
                logs.messages(Level.WARN) to Duration.ofNanos(System.nanoTime() - started)
            } finally {
                UnavailableRedis.shutdown(redisson)
            }
        }

    private fun completesAfter(delay: Duration): CompletionStage<String> {
        val delayed = CompletableFuture.delayedExecutor(delay.toMillis(), TimeUnit.MILLISECONDS)
        return CompletableFuture.supplyAsync({ VALUE }, delayed)
    }

    private fun spendTimeOutsideRedis(duration: Duration) {
        Thread.sleep(duration.toMillis())
    }

    private fun getSecret(redisson: RedissonClient): RFuture<String> = redisson.getBucket<String>(SECRET_KEY).getAsync()

    private companion object {
        const val OPERATION = "test-operation"
        const val TARGET = "v***@example.com/SIGNUP"
        const val SECRET_EMAIL = "victim@example.com"
        const val SECRET_KEY = "email-auth:limit:attempt:SIGNUP:$SECRET_EMAIL"
        const val VALUE = "counted"
        const val NOT_LIMITED = "한도 없이"
        val ONE_SECOND: Duration = Duration.ofSeconds(1)
        val SHORT_TIMEOUT: Duration = Duration.ofMillis(300)
        val LONG_TIMEOUT: Duration = Duration.ofSeconds(30)
        val SLACK: Duration = Duration.ofMillis(500)
        val SHORT_WAIT: Duration = Duration.ofMillis(100)
    }
}
