package com.example.mykku.config

import ch.qos.logback.classic.Level
import com.example.mykku.common.redis.LimitRedisClient
import com.example.mykku.common.redis.RedisCallBudget
import com.example.mykku.util.FullBacklogListener
import com.example.mykku.util.LogCapture
import com.example.mykku.util.UnavailableRedis
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.redisson.api.RedissonClient
import org.redisson.config.Config
import java.time.Duration
import java.util.concurrent.CompletableFuture

@DisplayName("한도용 Redis 클라이언트 설정 - 기동 때 연결하지 않아 Redis가 늦거나 없어도 앱 기동을 막지 않는다")
class LimitRedisConfigTest {

    @Test
    fun `Redis에 연결할 수 없어도 클라이언트를 만들고 첫 호출은 예외 없이 null로 끝난다`() {
        val client = LimitRedisConfig().limitRedisClient(primaryAt(UnavailableRedis.closedPortAddress()))

        try {
            val result = client.await(RedisCallBudget.of(Duration.ofSeconds(1)), OPERATION, TARGET) {
                it.getBucket<String>(KEY).getAsync()
            }

            assertThat(result).isNull()
        } finally {
            client.shutdown()
        }
    }

    @Test
    fun `처음 연결이 멈춰도 첫 호출은 연결 timeout이 아니라 남은 예산까지만 기다리고 null이다`() {
        FullBacklogListener().use { listener ->
            val client = LimitRedisConfig().limitRedisClient(primaryAt("redis://127.0.0.1:${listener.port}"))

            val (elapsed, warnings) = LogCapture(LimitRedisClient::class.java).use { logs ->
                timedProbe(client) to logs.messages(Level.WARN)
            }

            client.shutdown()
            assertThat(elapsed).isLessThan(SHORT_BUDGET.plus(SLACK))
            assertThat(warnings).singleElement().asString().contains("cause=TimeoutException")
        }
    }

    @Test
    fun `처음 연결이 멈춘 동안 다른 요청이 그 연결을 기다려도 각자 남은 예산까지만 기다린다`() {
        FullBacklogListener().use { listener ->
            val client = LimitRedisConfig().limitRedisClient(primaryAt("redis://127.0.0.1:${listener.port}"))

            val calls = List(CONCURRENT_CALLS) { CompletableFuture.supplyAsync { timedProbe(client) } }
            val elapsed = calls.map { it.join() }

            client.shutdown()
            assertThat(elapsed).allSatisfy { assertThat(it).isLessThan(SHORT_BUDGET.plus(SLACK)) }
        }
    }

    private fun timedProbe(client: LimitRedisClient): Duration {
        val started = System.nanoTime()
        client.await(RedisCallBudget.of(SHORT_BUDGET), OPERATION, TARGET) { it.getBucket<String>(KEY).getAsync() }
        return Duration.ofNanos(System.nanoTime() - started)
    }

    private fun primaryAt(address: String): RedissonClient {
        val primary = mock(RedissonClient::class.java)
        `when`(primary.config).thenReturn(Config().apply { useSingleServer().address = address })
        return primary
    }

    private companion object {
        const val OPERATION = "probe"
        const val TARGET = "limit-redis-config-test"
        const val KEY = "limit-redis-config-test:key"
        const val CONCURRENT_CALLS = 3
        val SHORT_BUDGET: Duration = Duration.ofMillis(50)
        val SLACK: Duration = Duration.ofMillis(150)
    }
}
