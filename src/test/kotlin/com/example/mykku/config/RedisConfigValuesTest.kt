package com.example.mykku.config

import com.example.mykku.BaseRepositoryTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.env.Environment

@DisplayName("운영 RedisConfig가 만드는 Redisson 설정 값(주소·DB·인증·코덱·timeout)")
class RedisConfigValuesTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var environment: Environment

    @Test
    fun `host·port·ssl만 있으면 redis 주소에 DB 0, 인증 없음, 기본 코덱과 timeout을 쓴다`() {
        val ssl = environment.getRequiredProperty("spring.data.redis.ssl.enabled", Boolean::class.java)
        val client = RedisConfig(
            environment.getRequiredProperty("spring.data.redis.host"),
            environment.getRequiredProperty("spring.data.redis.port"),
            ssl
        ).redissonClient()
        try {
            val server = client.config.useSingleServer()
            val host = environment.getRequiredProperty("spring.data.redis.host")
            val port = environment.getRequiredProperty("spring.data.redis.port")

            assertThat(server.address).isEqualTo("${if (ssl) "rediss" else "redis"}://$host:$port")
            assertThat(server.database).isZero()
            assertThat(server.username).isNull()
            assertThat(server.password).isNull()
            assertThat(server.timeout).isEqualTo(DEFAULT_TIMEOUT_MILLIS)
            assertThat(server.connectTimeout).isEqualTo(DEFAULT_CONNECT_TIMEOUT_MILLIS)
            assertThat(client.config.codec.javaClass.name).isEqualTo(DEFAULT_CODEC)
        } finally {
            client.shutdown()
        }
    }

    private companion object {
        const val DEFAULT_TIMEOUT_MILLIS = 3000
        const val DEFAULT_CONNECT_TIMEOUT_MILLIS = 10000
        const val DEFAULT_CODEC = "org.redisson.codec.Kryo5Codec"
    }
}
