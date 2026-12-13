package com.example.mykku.config

import org.redisson.Redisson
import org.redisson.api.RedissonClient
import org.redisson.config.Config
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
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
@EnableConfigurationProperties(RedisOptionalProperties::class)
class RedisConfig @Autowired constructor(
    @Value("\${spring.data.redis.host}")
    private val host: String,

    @Value("\${spring.data.redis.port}")
    private val port: String,

    @Value("\${spring.data.redis.ssl.enabled}")
    private val enabled: Boolean,

    private val optional: RedisOptionalProperties = RedisOptionalProperties(),
) {

    @Bean
    fun redissonClient(): RedissonClient = Redisson.create(config())

    internal fun config(): Config {
        val config = Config()
        val server = config.useSingleServer().setAddress(buildAddress())
        optional.username?.takeIf { it.isNotEmpty() }?.let { server.setUsername(it) }
        optional.password?.takeIf { it.isNotEmpty() }?.let { server.setPassword(it) }
        optional.database?.let { server.setDatabase(it) }
        optional.timeout?.let { server.setTimeout(Math.toIntExact(it.toMillis())) }
        return config
    }

    private fun buildAddress(): String {
        val protocol = if (enabled) "rediss" else "redis"
        return "$protocol://${host}:${port}"
    }
}

/**
 * spring.data.redis의 선택 값. @Value와 달리 바인딩은 SpEL(#{...})을 평가하지 않아 비밀번호를 글자 그대로 받는다.
 */
@ConfigurationProperties("spring.data.redis")
data class RedisOptionalProperties(
    val username: String? = null,
    val password: String? = null,
    val database: Int? = null,
    val timeout: Duration? = null,
)
