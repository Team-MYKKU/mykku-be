package com.example.mykku.config

import com.example.mykku.common.redis.RedisCallBudget
import com.example.mykku.util.UnavailableRedis
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.redisson.api.RedissonClient
import org.redisson.config.Config
import java.time.Duration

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

    private fun primaryAt(address: String): RedissonClient {
        val primary = mock(RedissonClient::class.java)
        `when`(primary.config).thenReturn(Config().apply { useSingleServer().address = address })
        return primary
    }

    private companion object {
        const val OPERATION = "probe"
        const val TARGET = "limit-redis-config-test"
        const val KEY = "limit-redis-config-test:key"
    }
}
