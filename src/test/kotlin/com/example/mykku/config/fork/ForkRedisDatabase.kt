package com.example.mykku.config.fork

import org.springframework.core.env.Environment

/**
 * fork 슬롯의 Redis DB 번호는 spring.data.redis.database로 넣고, 운영 RedisConfig가 그 값을 읽어 Redisson을 만든다.
 * 테스트가 Redisson 클라이언트를 따로 만들지 않으므로 인증·timeout 같은 설정도 운영과 같다.
 */
object ForkRedisDatabase {

    fun addressOf(environment: Environment): String {
        val ssl = environment.getRequiredProperty("spring.data.redis.ssl.enabled", Boolean::class.java)
        val host = environment.getRequiredProperty("spring.data.redis.host")
        val port = environment.getRequiredProperty("spring.data.redis.port")
        return "${if (ssl) "rediss" else "redis"}://$host:$port"
    }
}
