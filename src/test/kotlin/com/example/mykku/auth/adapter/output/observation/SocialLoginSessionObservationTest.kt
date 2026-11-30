package com.example.mykku.auth.adapter.output.observation

import com.example.mykku.auth.adapter.input.web.SessionApi
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.auth.support.OauthProviderFixtures.ACCESS_TOKEN
import com.example.mykku.common.observation.TransactionRecordingPublisher
import com.example.mykku.config.AuthObservationAsyncConfig
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.redisson.api.RedissonClient
import org.redisson.client.codec.StringCodec
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.MediaType
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.security.MessageDigest
import java.time.Duration

@DisplayName("소셜 로그인 세션 관측(켬) - P08o 짧은 트랜잭션 안에서 발행해 토큰 해시를 패밀리로 기록한다 (SEC-09 ③)")
class SocialLoginSessionObservationTest : OauthLoginTestSupport() {

    @Autowired
    private lateinit var observationProperties: SessionObservationProperties

    @Autowired
    private lateinit var sessionObservationAdapter: SessionObservationAdapter

    @Autowired
    private lateinit var redissonClient: RedissonClient

    @Autowired
    @Qualifier(AuthObservationAsyncConfig.EXECUTOR_BEAN_NAME)
    private lateinit var observationExecutor: ThreadPoolTaskExecutor

    @BeforeEach
    fun enableObservation() {
        observationProperties.enabled = true
    }

    @AfterEach
    fun disableObservation() {
        try {
            val pool = observationExecutor.threadPoolExecutor
            await().atMost(IDLE_TIMEOUT).until { pool.activeCount == 0 && pool.queue.isEmpty() }
        } finally {
            observationProperties.enabled = false
        }
    }

    @Test
    fun `카카오 로그인은 실제 트랜잭션 안에서 세션 시작을 발행하고 토큰 해시를 같은 패밀리로 기록한다`() {
        val server = bindMockServer()
        val body = OauthProviderFixtures.upstreamBody(SocialProvider.KAKAO, SOCIAL_ID, "fan$SOCIAL_ID@kakao.com")
        server.expectUpstream(SocialProvider.KAKAO, withSuccess(body, MediaType.APPLICATION_JSON))

        val (published, response) = recordingPublishes { login(SocialProvider.KAKAO, ACCESS_TOKEN) }

        val tokens = SessionApi.tokensOf(response.then().statusCode(200).extract().response())
        assertThat(published).containsExactly(TransactionRecordingPublisher.Published("SessionStarted", true))
        val family = await().atMost(IDLE_TIMEOUT).until({ familyOf(tokens.refresh) }) { it != null }!!
        assertThat(familyOf(tokens.access)).isEqualTo(family)
        assertThat(familyMember(family)).isEqualTo("${memberJpaRepository.findAll().single().id}")
    }

    private fun <T> recordingPublishes(block: () -> T): Pair<List<TransactionRecordingPublisher.Published>, T> {
        val original = ReflectionTestUtils.getField(sessionObservationAdapter, PUBLISHER_FIELD)
            as ApplicationEventPublisher
        val recording = TransactionRecordingPublisher(original)
        ReflectionTestUtils.setField(sessionObservationAdapter, PUBLISHER_FIELD, recording)
        try {
            val result = block()
            return recording.published to result
        } finally {
            ReflectionTestUtils.setField(sessionObservationAdapter, PUBLISHER_FIELD, original)
        }
    }

    private fun familyOf(token: String): String? =
        redissonClient.getBucket<String>("auth:session-observe:token:${sha256(token)}", StringCodec.INSTANCE).get()

    private fun familyMember(family: String): String? =
        redissonClient.getMap<String, String>("auth:session-observe:family:$family", StringCodec.INSTANCE)["member"]

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val SOCIAL_ID = "7001"
        const val PUBLISHER_FIELD = "applicationEventPublisher"
        val IDLE_TIMEOUT: Duration = Duration.ofSeconds(10)
    }
}
