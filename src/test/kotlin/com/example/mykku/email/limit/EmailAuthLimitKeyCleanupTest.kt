package com.example.mykku.email.limit

import com.example.mykku.BaseControllerTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import java.time.Duration
import java.util.UUID

@DisplayName("테스트 사이 한도 키 정리 - BaseControllerTest가 이 fork DB의 email-auth:limit:* 키만 지운다")
class EmailAuthLimitKeyCleanupTest : BaseControllerTest() {

    @Autowired
    private lateinit var redissonClient: RedissonClient

    private val token = UUID.randomUUID().toString()

    private val limitKey = "email-auth:limit:cleanup-probe:$token"

    private val codeKey = "email:verification:cleanup-probe-$token@example.com:SIGNUP"

    @AfterEach
    fun deleteProbes() {
        redissonClient.keys.delete(limitKey, codeKey)
    }

    @Test
    fun `테스트 시작 정리는 한도 키를 지우고 인증 코드 키는 남긴다`() {
        redissonClient.getBucket<String>(limitKey).set("1", Duration.ofMinutes(1))
        redissonClient.getBucket<String>(codeKey).set("482915", Duration.ofMinutes(1))

        baseSetUp()

        assertThat(redissonClient.getBucket<String>(limitKey).isExists).isFalse()
        assertThat(redissonClient.getBucket<String>(codeKey).get()).isEqualTo("482915")
    }
}
