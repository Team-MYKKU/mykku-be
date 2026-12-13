package com.example.mykku.config

import org.redisson.Redisson
import org.redisson.api.RedissonClient
import org.redisson.config.Config
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Duration

/**
 * 앱의 Redis 클라이언트는 Redisson 하나다. spring.data.redis.* 중 host·port·ssl.enabled는 늘 읽고,
 * username·password·database·timeout은 값이 있을 때만 Redisson 설정에 넣는다. 값이 없으면 Redisson 기본값
 * (인증 없음, DB 0, timeout 3초)을 그대로 쓴다.
 * 기본값이 있는 인자 때문에 생성자가 둘이라 @Autowired로 주입 생성자를 고른다.
 */
@Configuration
class RedisConfig @Autowired constructor(
    @Value("\${spring.data.redis.host}")
    private val host: String,

    @Value("\${spring.data.redis.port}")
    private val port: String,

    @Value("\${spring.data.redis.ssl.enabled}")
    private val enabled: Boolean,

    @Value("\${spring.data.redis.username:}")
    private val username: String? = null,

    @Value("\${spring.data.redis.password:}")
    private val password: String? = null,

    @Value("\${spring.data.redis.database:#{null}}")
    private val database: Int? = null,

    @Value("\${spring.data.redis.timeout:#{null}}")
    private val timeout: Duration? = null,
) {

    @Bean
    fun redissonClient(): RedissonClient = Redisson.create(config())

    internal fun config(): Config {
        val config = Config()
        val server = config.useSingleServer().setAddress(buildAddress())
        username?.takeIf { it.isNotEmpty() }?.let { server.setUsername(it) }
        password?.takeIf { it.isNotEmpty() }?.let { server.setPassword(it) }
        database?.let { server.setDatabase(it) }
        timeout?.let { server.setTimeout(Math.toIntExact(it.toMillis())) }
        return config
    }

    private fun buildAddress(): String {
        val protocol = if (enabled) "rediss" else "redis"
        return "$protocol://${host}:${port}"
    }
}
