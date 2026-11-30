package com.example.mykku.common.redis

import com.example.mykku.BaseControllerTest
import com.example.mykku.config.AuthObservationAsyncConfig
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.time.Duration
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

@DisplayName("테스트 사이 관측 정리 - BaseControllerTest가 앞 테스트의 관측 작업을 기다리고 이 fork DB의 가입 검증 표식·세션 관측 키를 지운다 (SEC-06·SEC-09)")
class ObservationKeyCleanupTest : BaseControllerTest() {

    @Autowired
    private lateinit var redissonClient: RedissonClient

    @Autowired
    @Qualifier(AuthObservationAsyncConfig.EXECUTOR_BEAN_NAME)
    private lateinit var observationExecutor: ThreadPoolTaskExecutor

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

    @Test
    fun `테스트 시작 정리는 앞 테스트가 인증 관측 실행기에 맡겨 아직 도는 작업이 끝나기를 기다린다`() {
        val finished = AtomicBoolean(false)
        observationExecutor.execute { finishSlowly(finished) }

        baseSetUp()

        assertThat(finished).isTrue()
    }

    private fun finishSlowly(finished: AtomicBoolean) {
        Thread.sleep(LATE_TASK_MILLIS)
        finished.set(true)
    }

    private companion object {
        const val LATE_TASK_MILLIS = 300L
    }
}
