package com.example.mykku.common.redis

import com.example.mykku.BaseControllerTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.redisson.api.RBucket
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.env.Environment
import org.springframework.test.util.ReflectionTestUtils
import java.time.Duration
import java.util.UUID

@DisplayName("한도용 Redis 클라이언트 빈 - 기존 클라이언트와 같은 DB·코덱, 짧은 timeout·재시도 0·작은 풀")
class LimitRedisClientIntegrationTest : BaseControllerTest() {

    @Autowired
    private lateinit var limitRedisClient: LimitRedisClient

    @Autowired
    private lateinit var redissonClient: RedissonClient

    @Autowired
    private lateinit var environment: Environment

    private val key = "limit-redis-client-test:${UUID.randomUUID()}"

    @AfterEach
    fun deleteOwnKey() {
        sharedBucket().delete()
    }

    @Test
    fun `기존 클라이언트가 저장한 값을 같은 값일 때만 compare-and-delete로 지우고 다른 값이면 남긴다`() {
        sharedBucket().set(STORED_CODE, Duration.ofMinutes(1))

        assertThat(compareAndDelete(OTHER_CODE)).isFalse()
        assertThat(sharedBucket().get()).isEqualTo(STORED_CODE)

        assertThat(compareAndDelete(STORED_CODE)).isTrue()
        assertThat(sharedBucket().isExists).isFalse()
    }

    @Test
    fun `전용 클라이언트가 쓴 값은 기존 클라이언트가 같은 값으로 읽는다`() {
        limitRedisClient.await(budget(), OPERATION, TARGET) {
            it.getBucket<String>(key).setAsync(STORED_CODE, Duration.ofMinutes(1))
        }

        assertThat(sharedBucket().get()).isEqualTo(STORED_CODE)
        assertThat(sharedBucket().remainTimeToLive()).isPositive()
    }

    @Test
    fun `전용 클라이언트는 기존 클라이언트의 주소·DB와 기본 코덱을 그대로 쓰고 timeout 300ms·재시도 0·풀 최대 8이다`() {
        val config = (ReflectionTestUtils.getField(limitRedisClient, "redisson") as RedissonClient).config
        val server = config.useSingleServer()
        val shared = redissonClient.config

        assertThat(server.database)
            .isEqualTo(environment.getRequiredProperty("spring.data.redis.database", Int::class.java))
            .isEqualTo(shared.useSingleServer().database)
        assertThat(server.address).isEqualTo(shared.useSingleServer().address)
        assertThat(config.isLazyInitialization).isTrue()
        assertThat(config.codec.javaClass).isEqualTo(shared.codec.javaClass)
        assertThat(listOf(server.timeout, server.connectTimeout, server.retryAttempts)).containsExactly(300, 300, 0)
        assertThat(listOf(server.connectionMinimumIdleSize, server.connectionPoolSize)).containsExactly(1, 8)
    }

    private fun compareAndDelete(expected: String): Boolean? = limitRedisClient.await(budget(), OPERATION, TARGET) {
        it.getBucket<String>(key).compareAndSetAsync(expected, null)
    }

    private fun sharedBucket(): RBucket<String> = redissonClient.getBucket(key)

    private fun budget(): RedisCallBudget = RedisCallBudget.of(Duration.ofSeconds(1))

    private companion object {
        const val STORED_CODE = "482915"
        const val OTHER_CODE = "482916"
        const val OPERATION = "test-operation"
        const val TARGET = "test-target"
    }
}
