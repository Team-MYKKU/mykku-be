package com.example.mykku.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.redisson.config.Config
import java.time.Duration

@DisplayName("RedisConfig 선택 바인딩 - username·password·database·timeout은 값이 있을 때만 Redisson에 넣는다")
class RedisConfigBindingTest {

    @Test
    fun `선택 값이 없거나 빈 문자열이면 Redisson 기본값(인증 없음·DB 0·timeout 3초)을 쓴다`() {
        val defaults = Config().useSingleServer()

        listOf(
            RedisConfig(HOST, PORT, false),
            RedisConfig(HOST, PORT, false, username = "", password = "", database = null, timeout = null),
        ).forEach {
            val server = it.config().useSingleServer()

            assertThat(server.address).isEqualTo("redis://$HOST:$PORT")
            assertThat(server.username).isNull()
            assertThat(server.password).isNull()
            assertThat(server.database).isEqualTo(defaults.database).isZero()
            assertThat(server.timeout).isEqualTo(defaults.timeout)
        }
    }

    @Test
    fun `선택 값이 있으면 그대로 넣고 ssl이면 rediss 주소를 쓴다`() {
        val server = RedisConfig(
            HOST, PORT, true,
            username = "app", password = "pw", database = 3, timeout = Duration.ofMillis(1500)
        ).config().useSingleServer()

        assertThat(server.address).isEqualTo("rediss://$HOST:$PORT")
        assertThat(server.username).isEqualTo("app")
        assertThat(server.password).isEqualTo("pw")
        assertThat(server.database).isEqualTo(3)
        assertThat(server.timeout).isEqualTo(1500)
    }

    @Test
    fun `한도용 클라이언트는 주 클라이언트의 주소·DB·인증을 그대로 받고 timeout은 자기 값을 쓴다`() {
        val shared = RedisConfig(
            HOST, PORT, false,
            username = "app", password = "pw", database = 2, timeout = Duration.ofSeconds(5)
        ).config().useSingleServer()

        val limit = LimitRedisConfig().config(shared).useSingleServer()

        assertThat(limit.address).isEqualTo(shared.address)
        assertThat(limit.database).isEqualTo(2)
        assertThat(limit.username).isEqualTo("app")
        assertThat(limit.password).isEqualTo("pw")
        assertThat(limit.timeout).isEqualTo(LIMIT_COMMAND_TIMEOUT_MILLIS)
    }

    @Test
    fun `인증 값이 없으면 한도용 클라이언트도 인증 없이 연결한다`() {
        val shared = RedisConfig(HOST, PORT, false).config().useSingleServer()
        val limit = LimitRedisConfig().config(shared).useSingleServer()

        assertThat(limit.username).isNull()
        assertThat(limit.password).isNull()
        assertThat(limit.database).isZero()
    }

    private companion object {
        const val HOST = "redis.internal"
        const val PORT = "6379"
        const val LIMIT_COMMAND_TIMEOUT_MILLIS = 300
    }
}
