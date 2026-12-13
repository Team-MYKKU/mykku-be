package com.example.mykku.config

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.util.UnavailableRedis
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.health.contributor.Status
import org.springframework.boot.test.context.runner.ApplicationContextRunner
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
    fun `컨텍스트의 Redisson은 운영 RedisConfig가 만든 설정 그대로이고 fork 슬롯 DB만 spring_data_redis로 받는다`() {
        val injected = redissonClient.config.useSingleServer()
        val expected = redisConfig.config().useSingleServer()
        val database = environment.getRequiredProperty("spring.data.redis.database", Int::class.java)

        assertThat(injected.database).isEqualTo(database).isEqualTo(expected.database)
        assertThat(injected.address).isEqualTo(expected.address)
        assertThat(injected.username).isNull()
        assertThat(injected.password).isNull()
        assertThat(injected.timeout).isEqualTo(expected.timeout).isEqualTo(DEFAULT_TIMEOUT_MILLIS)
    }

    @Test
    fun `management_health_redis_enabled나 defaults_enabled를 끄면 redis 지표를 만들지 않는다`() {
        val runner = ApplicationContextRunner()
            .withBean(RedissonClient::class.java, { mock(RedissonClient::class.java) })
            .withUserConfiguration(RedisHealthIndicator::class.java)

        runner.run { assertThat(it).hasSingleBean(RedisHealthIndicator::class.java) }
        runner.withPropertyValues("management.health.redis.enabled=false")
            .run { assertThat(it).doesNotHaveBean(RedisHealthIndicator::class.java) }
        runner.withPropertyValues("management.health.defaults.enabled=false")
            .run { assertThat(it).doesNotHaveBean(RedisHealthIndicator::class.java) }
    }

    private companion object {
        const val REDIS = "redis"
        const val DEFAULT_TIMEOUT_MILLIS = 3000
    }
}
