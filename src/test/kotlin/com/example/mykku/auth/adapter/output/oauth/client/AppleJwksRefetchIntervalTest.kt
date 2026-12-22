package com.example.mykku.auth.adapter.output.oauth.client

import com.example.mykku.auth.adapter.output.oauth.OauthFailureCause
import com.example.mykku.auth.adapter.output.oauth.dto.AppleUserInfo
import com.example.mykku.auth.config.AppleJwksProperties
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.auth.support.AppleIdTokenFixtures
import com.example.mykku.auth.support.AppleIdTokenFixtures.Claims
import com.example.mykku.auth.support.AppleIdTokenFixtures.KID
import com.example.mykku.auth.support.AppleIdTokenFixtures.ROTATED_KEY
import com.example.mykku.auth.support.AppleIdTokenFixtures.ROTATED_KID
import com.example.mykku.auth.support.AppleIdTokenFixtures.SIGNING_KEY
import com.example.mykku.auth.support.AppleIdTokenFixtures.SUB
import com.example.mykku.auth.support.ConcurrentCall
import com.example.mykku.auth.support.MutableClock
import com.example.mykku.auth.support.UpstreamGate
import com.example.mykku.config.Jackson2CompatibleDefaults
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.springframework.http.HttpMethod
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus
import org.springframework.web.client.RestClient
import java.time.Duration
import java.security.PublicKey
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@Timeout(value = 60, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
@DisplayName("Apple JWKS 재조회 간격 - 캐시에 없는 kid는 마지막으로 성공한 조회 뒤 30초가 지나야 다시 조회하고 그 안에서는 503 AU402다 (SEC-17)")
class AppleJwksRefetchIntervalTest {

    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val clock = MutableClock(T0)
    private val client = AppleOauthClient(builder.build(), MAPPER, clock = clock)
    private val gate = UpstreamGate()

    @AfterEach
    fun releaseAndVerify() {
        gate.release()
        server.verify()
    }

    @Test
    fun `조회 뒤 30초가 안 돼 온 캐시에 없는 kid는 JWKS를 다시 부르지 않고 503 AU402이며 원인 태그만 남긴다`() {
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        client.verifyAndGetUserInfo(idToken())
        clock.advance(INTERVAL.minusNanos(1))

        val exception = assertServerError(runCatching { client.verifyAndGetUserInfo(rotatedToken()) })

        assertThat(exception.message).contains(THROTTLED_TAG).doesNotContain(ROTATED_KID)
        assertThat(exception.cause).isNull()
    }

    @Test
    fun `조회 뒤 정확히 30초가 지나면 캐시에 없는 kid로 JWKS를 다시 조회해 새 키로 검증한다`() {
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY, ROTATED_KID to ROTATED_KEY))
        client.verifyAndGetUserInfo(idToken())
        clock.advance(INTERVAL)

        assertThat(client.verifyAndGetUserInfo(rotatedToken()).sub).isEqualTo(SUB)
    }

    @Test
    fun `새 키는 간격 안에서는 503 AU402이고 간격이 지난 뒤 한 번 다시 조회하면 그 뒤로는 캐시로 검증한다`() {
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY, ROTATED_KID to ROTATED_KEY))
        client.verifyAndGetUserInfo(idToken())

        clock.advance(Duration.ofSeconds(10))
        assertServerError(runCatching { client.verifyAndGetUserInfo(rotatedToken()) })
        clock.advance(Duration.ofSeconds(20))
        val afterInterval = client.verifyAndGetUserInfo(rotatedToken())
        val cached = client.verifyAndGetUserInfo(rotatedToken())

        assertThat(listOf(afterInterval.sub, cached.sub)).containsOnly(SUB)
    }

    @Test
    fun `간격 안에서 거절된 kid가 있어도 마지막 조회 시각은 그대로라 간격은 늘어나지 않는다`() {
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY, ROTATED_KID to ROTATED_KEY))
        client.verifyAndGetUserInfo(idToken())

        clock.advance(Duration.ofSeconds(29))
        assertServerError(runCatching { client.verifyAndGetUserInfo(rotatedToken()) })
        clock.advance(Duration.ofSeconds(1))

        assertThat(client.verifyAndGetUserInfo(rotatedToken()).sub).isEqualTo(SUB)
    }

    @Test
    fun `실패한 조회는 간격을 시작하지 않아 바로 다음 요청이 JWKS를 다시 조회한다`() {
        expectJwks(withRawStatus(500))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        assertServerError(runCatching { client.verifyAndGetUserInfo(idToken()) })
        clock.advance(Duration.ofSeconds(1))

        assertThat(client.verifyAndGetUserInfo(idToken()).sub).isEqualTo(SUB)
    }

    @Test
    fun `진행 중인 조회를 함께 기다린 요청은 그 결과에 kid가 없으면 다음 조회 없이 503 AU402다`() {
        expectJwks(gate.hold(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY)))

        val leader = ConcurrentCall("apple-interval-leader") { client.verifyAndGetUserInfo(idToken()) }
        gate.awaitArrival()
        val follower = ConcurrentCall("apple-interval-follower") { client.verifyAndGetUserInfo(rotatedToken()) }
        follower.awaitWaitingForSharedFetch()
        gate.release()

        assertThat(leader.outcome().getOrThrow().sub).isEqualTo(SUB)
        assertServerError(follower.outcome())
    }

    @Test
    fun `캐시에 있는 kid는 재조회 간격과 관계없이 60분이 지나면 다시 조회한다`() {
        val properties = AppleJwksProperties().apply { unknownKidRefetchInterval = Duration.ofHours(2) }
        val longIntervalClient = AppleOauthClient(builder.build(), MAPPER, clock = clock, jwksProperties = properties)
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        longIntervalClient.verifyAndGetUserInfo(idToken())
        clock.advance(Duration.ofMinutes(60))

        assertThat(longIntervalClient.verifyAndGetUserInfo(idToken()).sub).isEqualTo(SUB)
    }

    @Test
    fun `재조회 간격은 oauth apple-jwks unknown-kid-refetch-interval 설정 값을 따른다`() {
        val properties = AppleJwksProperties().apply { unknownKidRefetchInterval = Duration.ofSeconds(10) }
        val shortIntervalClient = AppleOauthClient(builder.build(), MAPPER, clock = clock, jwksProperties = properties)
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY, ROTATED_KID to ROTATED_KEY))
        shortIntervalClient.verifyAndGetUserInfo(idToken())
        clock.advance(Duration.ofSeconds(10).minusNanos(1))
        assertServerError(runCatching { shortIntervalClient.verifyAndGetUserInfo(rotatedToken()) })

        clock.advance(Duration.ofNanos(1))

        assertThat(shortIntervalClient.verifyAndGetUserInfo(rotatedToken()).sub).isEqualTo(SUB)
    }

    @Test
    fun `재조회 간격 설정이 0 이하이면 기본 30초로 막는다`() {
        val properties = AppleJwksProperties().apply { unknownKidRefetchInterval = Duration.ZERO }
        val zeroIntervalClient = AppleOauthClient(builder.build(), MAPPER, clock = clock, jwksProperties = properties)
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        zeroIntervalClient.verifyAndGetUserInfo(idToken())
        clock.advance(Duration.ofSeconds(29))

        assertServerError(runCatching { zeroIntervalClient.verifyAndGetUserInfo(rotatedToken()) })
    }

    @Test
    fun `시계가 마지막 조회보다 뒤로 돌아가면 간격 밖으로 보고 캐시에 없는 kid로 다시 조회한다`() {
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY, ROTATED_KID to ROTATED_KEY))
        client.verifyAndGetUserInfo(idToken())
        clock.advance(Duration.ofHours(-1))

        assertThat(client.verifyAndGetUserInfo(rotatedToken()).sub).isEqualTo(SUB)
    }

    @Test
    fun `새 조회 시작이 거절된 사이 다른 조회가 그 kid를 캐시했으면 거절하지 않고 그 키로 검증한다`() {
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY, ROTATED_KID to ROTATED_KEY))
        client.verifyAndGetUserInfo(idToken())
        ReflectionTestUtils.setField(client, "cachedAppleKeys", CachedAfterChecks(cachedKeys(), ROTATED_KID))

        assertThat(client.verifyAndGetUserInfo(rotatedToken()).sub).isEqualTo(SUB)
    }

    @Test
    fun `캐시 확인 뒤 다른 요청의 조회가 끝났는데 kid가 여전히 없으면 멈췄던 요청은 그 조회 뒤 30초 안이라 다시 조회하지 않는다`() {
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        client.verifyAndGetUserInfo(idToken())
        clock.advance(BEYOND_INTERVAL)
        val refresher = refreshByOtherRequestAfterFirstCheck()

        val exception = assertServerError(runCatching { client.verifyAndGetUserInfo(rotatedToken()) })

        assertThat(exception.message).contains(THROTTLED_TAG)
        assertServerError(refresher.outcome())
    }

    @Test
    fun `캐시 확인 뒤 다른 요청의 조회가 그 kid를 캐시했으면 멈췄던 요청은 다시 조회하지 않고 그 키로 검증한다`() {
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY, ROTATED_KID to ROTATED_KEY))
        client.verifyAndGetUserInfo(idToken())
        clock.advance(BEYOND_INTERVAL)
        val refresher = refreshByOtherRequestAfterFirstCheck()

        val resumed = client.verifyAndGetUserInfo(rotatedToken())

        assertThat(listOf(resumed.sub, refresher.outcome().getOrThrow().sub)).containsOnly(SUB)
    }

    private fun refreshByOtherRequestAfterFirstCheck(): Refresher {
        val refresher = Refresher()
        val keys = RefreshedAfterFirstCheck(cachedKeys(), ROTATED_KID) {
            clock.advance(OTHER_REQUEST_DELAY)
            refresher.run { client.verifyAndGetUserInfo(rotatedToken()) }
        }
        ReflectionTestUtils.setField(client, "cachedAppleKeys", keys)
        return refresher
    }

    private class Refresher {

        @Volatile
        private var call: ConcurrentCall<AppleUserInfo>? = null

        fun run(block: () -> AppleUserInfo) {
            call = ConcurrentCall("apple-other-request", block).also { it.outcome() }
        }

        fun outcome(): Result<AppleUserInfo> = checkNotNull(call) { "다른 요청이 실행되지 않았습니다" }.outcome()
    }

    private class RefreshedAfterFirstCheck(
        keys: Map<String, PublicKey>,
        private val kid: String,
        private val otherRequest: () -> Unit
    ) : ConcurrentHashMap<String, PublicKey>(keys) {

        private val fired = AtomicBoolean()

        override fun containsKey(key: String): Boolean {
            if (key != kid || !fired.compareAndSet(false, true)) return super.containsKey(key)
            val cachedBefore = super.containsKey(key)
            otherRequest()
            return cachedBefore
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun cachedKeys(): Map<String, PublicKey> =
        ReflectionTestUtils.getField(client, "cachedAppleKeys") as Map<String, PublicKey>

    private class CachedAfterChecks(keys: Map<String, PublicKey>, private val kid: String) :
        ConcurrentHashMap<String, PublicKey>(keys) {

        private val checks = AtomicInteger()

        override fun containsKey(key: String): Boolean =
            if (key == kid && checks.getAndIncrement() < CHECKS_BEFORE_GATE) false else super.containsKey(key)
    }

    private fun assertServerError(outcome: Result<AppleUserInfo>): AuthException {
        val exception = outcome.exceptionOrNull()
        assertThat(exception).isInstanceOf(AuthException::class.java)
        assertThat((exception as AuthException).errorCode).isEqualTo(AuthErrorCode.OAUTH_SERVER_ERROR)
        return exception
    }

    private fun expectJwks(response: ResponseCreator) {
        server.expect(requestTo(APPLE_KEYS_URL)).andExpect(method(HttpMethod.GET)).andRespond(response)
    }

    private fun idToken(): String = AppleIdTokenFixtures.idToken()

    private fun rotatedToken(): String =
        AppleIdTokenFixtures.idToken(Claims(kid = ROTATED_KID, signer = ROTATED_KEY.private))

    private companion object {
        const val APPLE_KEYS_URL = "https://appleid.apple.com/auth/keys"
        val THROTTLED_TAG = OauthFailureCause.KID_REFETCH_THROTTLED.tag
        val MAPPER = Jackson2CompatibleDefaults.jsonMapper()
        val T0: Instant = Instant.parse("2026-11-01T00:00:00Z")
        val INTERVAL: Duration = Duration.ofSeconds(30)
        val BEYOND_INTERVAL: Duration = Duration.ofSeconds(60)
        val OTHER_REQUEST_DELAY: Duration = Duration.ofSeconds(5)
        const val CHECKS_BEFORE_GATE = 2
    }
}
