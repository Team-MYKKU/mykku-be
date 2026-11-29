package com.example.mykku.common.redis

import com.example.mykku.BaseControllerTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import java.time.Duration
import java.util.UUID

@DisplayName("테스트 사이 관측 키 정리 - BaseControllerTest가 이 fork DB의 가입 검증 표식·세션 관측 키를 지운다 (SEC-06·SEC-09)")
class ObservationKeyCleanupTest : BaseControllerTest() {

    @Autowired
    private lateinit var redissonClient: RedissonClient

    private val token = UUID.randomUUID().toString()

    private val markerKey = "email-auth:signup-verified:cleanup-probe-$token@example.com"

    private val sessionKey = "auth:session-observe:token:cleanup-probe-$token"

    private val codeKey = "email:verification:cleanup-probe-$token@example.com:SIGNUP"

    @AfterEach
    fun deleteProbes() {
        redissonClient.keys.delete(markerKey, sessionKey, codeKey)
    }

    @Test
    fun `테스트 시작 정리는 가입 검증 표식과 세션 관측 키를 지우고 인증 코드 키는 남긴다`() {
        listOf(markerKey, sessionKey, codeKey).forEach {
            redissonClient.getBucket<String>(it).set("probe", Duration.ofMinutes(1))
        }

        baseSetUp()

        assertThat(redissonClient.getBucket<String>(markerKey).isExists).isFalse()
        assertThat(redissonClient.getBucket<String>(sessionKey).isExists).isFalse()
        assertThat(redissonClient.getBucket<String>(codeKey).get()).isEqualTo("probe")
    }
}
