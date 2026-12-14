package com.example.mykku.config

import org.redisson.api.RedissonClient
import org.redisson.api.redisnode.RedisNodes
import org.springframework.boot.health.autoconfigure.contributor.ConditionalOnEnabledHealthIndicator
import org.springframework.boot.health.contributor.AbstractHealthIndicator
import org.springframework.boot.health.contributor.Health
import org.springframework.stereotype.Component
import java.util.concurrent.TimeUnit

/**
 * /actuator/health의 'redis' 지표. 앱이 쓰는 RedissonClient의 연결 풀로 PING을 보내 응답하면 UP, 아니면 DOWN이다.
 * 빈 이름(redisHealthIndicator)에서 접미사를 뗀 'redis'가 지표 이름이 된다. 예전 Lettuce 지표처럼
 * management.health.redis.enabled·management.health.defaults.enabled를 따른다.
 */
@Component
@ConditionalOnEnabledHealthIndicator("redis")
class RedisHealthIndicator(
    private val redissonClient: RedissonClient,
) : AbstractHealthIndicator("Redis health check failed") {

    override fun doHealthCheck(builder: Health.Builder) {
        val reachable = redissonClient.getRedisNodes(RedisNodes.SINGLE).instance
            .ping(PING_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        if (reachable) builder.up() else builder.down()
    }

    private companion object {
        const val PING_TIMEOUT_MILLIS = 2_000L
    }
}
