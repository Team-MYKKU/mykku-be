package com.example.mykku.auth.support

import com.example.mykku.auth.adapter.output.oauth.audience.OauthAudienceLookup
import com.example.mykku.auth.config.OauthAudienceProperties
import com.example.mykku.config.OauthAudienceAsyncConfig
import com.example.mykku.member.domain.vo.SocialProvider
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.awaitility.Awaitility.await
import org.awaitility.core.ConditionFactory
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.http.HttpHeaders
import org.springframework.http.client.ClientHttpRequestFactory
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.web.client.RestClient
import java.time.Duration

abstract class OauthAudienceTestSupport : OauthLoginTestSupport() {

    @Autowired
    protected lateinit var audienceProperties: OauthAudienceProperties

    @Autowired
    protected lateinit var audienceLookup: OauthAudienceLookup

    @Autowired
    @Qualifier(OauthAudienceAsyncConfig.EXECUTOR_BEAN_NAME)
    protected lateinit var observer: ThreadPoolTaskExecutor

    private lateinit var originalLookupClient: RestClient
    private lateinit var savedSettings: AudienceSettings
    private var lookupServer: MockRestServiceServer? = null

    @BeforeEach
    fun saveAudienceSettings() {
        originalLookupClient = ReflectionTestUtils.getField(audienceLookup, LOOKUP_CLIENT_FIELD) as RestClient
        savedSettings = AudienceSettings.of(audienceProperties)
    }

    @AfterEach
    fun restoreAudienceSettings() {
        try {
            awaitObserverIdle()
            lookupServer?.verify()
        } finally {
            lookupServer = null
            ReflectionTestUtils.setField(audienceLookup, LOOKUP_CLIENT_FIELD, originalLookupClient)
            savedSettings.restoreTo(audienceProperties)
        }
    }

    protected fun bindLookupServer(): MockRestServiceServer {
        val builder = RestClient.builder()
        val server = MockRestServiceServer.bindTo(builder).build()
        useLookupClient(builder.build())
        lookupServer = server
        return server
    }

    protected fun useLookupClient(client: RestClient) {
        ReflectionTestUtils.setField(audienceLookup, LOOKUP_CLIENT_FIELD, client)
    }

    protected fun lookupRequestFactory(): ClientHttpRequestFactory =
        ReflectionTestUtils.getField(originalLookupClient, "clientRequestFactory") as ClientHttpRequestFactory

    protected fun allow(provider: SocialProvider, values: List<String>, enforce: Boolean) {
        val google = audienceProperties.google
        val kakao = audienceProperties.kakao
        val apple = audienceProperties.apple
        when (provider) {
            SocialProvider.GOOGLE -> google.also { it.allowedClientIds = values }.enforce = enforce
            SocialProvider.KAKAO -> kakao.also { it.allowedAppIds = values }.enforce = enforce
            SocialProvider.APPLE -> apple.also { it.allowedAudiences = values }.enforce = enforce
            else -> throw IllegalArgumentException(provider.name)
        }
    }

    protected fun loginAs(
        provider: SocialProvider,
        token: String,
        userAgent: String = AudienceFixtures.USER_AGENT
    ): Response {
        val tokenField = if (provider == SocialProvider.APPLE) "idToken" else "accessToken"
        return RestAssured.given()
            .header(HttpHeaders.USER_AGENT, userAgent)
            .contentType(ContentType.JSON)
            .body(mapOf("provider" to provider.name, tokenField to token))
            .`when`()
            .post("/api/v1/auth/mobile/login")
    }

    protected fun submittedObservations(): Long = observer.threadPoolExecutor.taskCount

    protected fun completedObservations(): Long = observer.threadPoolExecutor.completedTaskCount

    protected fun awaitObservations(baseline: Long, count: Long) {
        promptAwait().until { completedObservations() >= baseline + count }
    }

    protected fun awaitObserverIdle() {
        promptAwait().during(IDLE_STABLE).until {
            observer.activeCount == 0 && observer.threadPoolExecutor.queue.isEmpty()
        }
    }

    private fun promptAwait(): ConditionFactory =
        await().pollDelay(Duration.ZERO).pollInterval(OBSERVER_POLL).atMost(OBSERVER_WAIT)

    private data class AudienceSettings(
        val google: Pair<List<String>, Boolean>,
        val kakao: Pair<List<String>, Boolean>,
        val apple: Pair<List<String>, Boolean>,
        val timeouts: Triple<Duration, Duration, Duration>
    ) {
        fun restoreTo(properties: OauthAudienceProperties) {
            properties.google.apply { allowedClientIds = google.first; enforce = google.second }
            properties.kakao.apply { allowedAppIds = kakao.first; enforce = kakao.second }
            properties.apple.apply { allowedAudiences = apple.first; enforce = apple.second }
            properties.checkConnectTimeout = timeouts.first
            properties.checkReadTimeout = timeouts.second
            properties.enforceBudget = timeouts.third
        }

        companion object {
            fun of(properties: OauthAudienceProperties) = AudienceSettings(
                properties.google.allowedClientIds to properties.google.enforce,
                properties.kakao.allowedAppIds to properties.kakao.enforce,
                properties.apple.allowedAudiences to properties.apple.enforce,
                Triple(properties.checkConnectTimeout, properties.checkReadTimeout, properties.enforceBudget)
            )
        }
    }

    protected companion object {
        const val LOOKUP_CLIENT_FIELD = "restClient"
        val OBSERVER_WAIT: Duration = Duration.ofSeconds(20)
        val OBSERVER_POLL: Duration = Duration.ofMillis(10)
        val IDLE_STABLE: Duration = Duration.ofMillis(50)
    }
}
