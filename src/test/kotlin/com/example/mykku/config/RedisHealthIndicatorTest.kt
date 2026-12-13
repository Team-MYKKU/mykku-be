package com.example.mykku.config

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.util.UnavailableRedis
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.health.contributor.Status
import org.springframework.boot.health.registry.HealthContributorRegistry
import org.springframework.core.env.Environment
import java.time.Duration

@DisplayName("/actuator/health의 'redis' 지표 - 앱이 쓰는 RedissonClient로 PING한다")
class RedisHealthIndicatorTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var registry: HealthContributorRegistry

    @Autowired
    private lateinit var redissonClient: RedissonClient

    @Autowired
    private lateinit var redisConfig: RedisConfig

    @Autowired
    private lateinit var environment: Environment

    @Test
    fun `redis 지표는 Redisson PING 지표 하나이고 Redis가 응답하면 UP이다`() {
        val contributor = registry.getContributor(REDIS)

        assertThat(contributor).isInstanceOf(RedisHealthIndicator::class.java)
        assertThat((contributor as RedisHealthIndicator).health().status).isEqualTo(Status.UP)
    }

    @Test
    fun `Redis에 연결할 수 없으면 DOWN이다`() {
        val unavailable = UnavailableRedis.client(UnavailableRedis.closedPortAddress(), Duration.ofMillis(300))
        try {
            assertThat(RedisHealthIndicator(unavailable).health().status).isEqualTo(Status.DOWN)
        } finally {
            UnavailableRedis.shutdown(unavailable)
        }
    }

    @Test
    fun `컨텍스트의 RedisConfig는 spring_data_redis 값을 읽고 없는 인증 값은 비워 둔다`() {
        val server = redisConfig.config().useSingleServer()

        val database = environment.getRequiredProperty("spring.data.redis.database", Int::class.java)

        assertThat(server.database).isEqualTo(database)
        assertThat(server.database).isEqualTo(redissonClient.config.useSingleServer().database)
        assertThat(server.username).isNull()
        assertThat(server.password).isNull()
        assertThat(server.timeout).isEqualTo(DEFAULT_TIMEOUT_MILLIS)
    }

    private companion object {
        const val REDIS = "redis"
        const val DEFAULT_TIMEOUT_MILLIS = 3000
    }
}
