package com.example.mykku.auth.adapter.output.oauth.client

import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.auth.support.AppleIdTokenFixtures
import com.example.mykku.auth.support.AppleIdTokenFixtures.Claims
import com.example.mykku.auth.support.AppleIdTokenFixtures.KID
import com.example.mykku.auth.support.AppleIdTokenFixtures.ROTATED_KEY
import com.example.mykku.auth.support.AppleIdTokenFixtures.ROTATED_KID
import com.example.mykku.auth.support.AppleIdTokenFixtures.SIGNING_KEY
import com.example.mykku.auth.support.AppleIdTokenFixtures.SPARE_KEY
import com.example.mykku.auth.support.AppleIdTokenFixtures.SPARE_KID
import com.example.mykku.auth.support.AppleIdTokenFixtures.SUB
import com.example.mykku.auth.support.MutableClock
import com.example.mykku.config.Jackson2CompatibleDefaults
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.http.HttpMethod
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.client.ExpectedCount
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.web.client.RestClient
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime

@DisplayName("Apple JWKS 캐시 — 부분 해석·빈 keys·JWKS에서 빠진 kid, 캐시에 없는 kid의 재조회는 30초 간격 (BUG-09 고정·SEC-17)")
class AppleJwksCurrentBehaviorTest {

    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val clock = MutableClock(Instant.parse("2026-11-01T00:00:00Z"))
    private val client = AppleOauthClient(builder.build(), MAPPER, clock = clock)

    @AfterEach
    fun verifyJwksRequests() {
        server.verify()
    }

    @Test
    fun `JWKS 해석이 도중에 실패하면 503 AU402이고 조회 시각이 남지 않아 다음 요청은 같은 kid도 JWKS를 다시 조회한다`() {
        expectJwks(AppleIdTokenFixtures.jwksOfEntries(jwk(KID), jwk(ROTATED_KID) - "n"))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))

        assertRejected(idToken(), AuthErrorCode.OAUTH_SERVER_ERROR)

        assertThat(client.verifyAndGetUserInfo(idToken()).sub).isEqualTo(SUB)
    }

    @Test
    fun `해석이 도중에 실패해도 앞서 읽은 키는 남아 이전 조회 시각이 60분 안이면 다시 조회하지 않고 그 키로 검증한다`() {
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        expectJwks(AppleIdTokenFixtures.jwksOfEntries(jwk(ROTATED_KID), jwk(SPARE_KID) - "n"))
        client.verifyAndGetUserInfo(idToken())
        clock.advance(REFETCH_INTERVAL)

        assertRejected(rotatedToken(), AuthErrorCode.OAUTH_SERVER_ERROR)

        assertThat(client.verifyAndGetUserInfo(rotatedToken()).sub).isEqualTo(SUB)
    }

    @Test
    fun `빈 keys 배열은 성공한 조회라 503 AU402 뒤 30초 안의 요청은 다시 조회하지 않고 503 AU402다`() {
        expectJwks(AppleIdTokenFixtures.jwksOfEntries())

        assertRejected(idToken(), AuthErrorCode.OAUTH_SERVER_ERROR)
        clock.advance(REFETCH_INTERVAL.minusNanos(1))

        assertRejected(idToken(), AuthErrorCode.OAUTH_SERVER_ERROR)
    }

    @Test
    fun `빈 keys 배열은 503 AU402이고 30초가 지나면 캐시에 키가 없어 다음 요청이 JWKS를 다시 조회한다`() {
        expectJwks(AppleIdTokenFixtures.jwksOfEntries())
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))

        assertRejected(idToken(), AuthErrorCode.OAUTH_SERVER_ERROR)
        clock.advance(REFETCH_INTERVAL)

        assertThat(client.verifyAndGetUserInfo(idToken()).sub).isEqualTo(SUB)
    }

    @ParameterizedTest(name = "빠진 kid {0} -> {2}")
    @MethodSource("retiredKidRejections")
    fun `60분 뒤 다시 받은 JWKS에서 빠진 kid의 토큰도 남은 키로 검증해 지금 매핑대로 거부한다`(
        case: String,
        claims: Claims,
        expected: AuthErrorCode
    ) {
        retireKidAfterTtl()

        assertRejected(AppleIdTokenFixtures.idToken(claims), expected)
    }

    @Test
    fun `모르는 kid 재조회와 다음 60분 주기 재조회 뒤에도 빠진 kid는 G가 지나기 전에는 맵에 남아 200이다`() {
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        expectJwks(AppleIdTokenFixtures.jwks(ROTATED_KID to ROTATED_KEY), ExpectedCount.times(2))
        client.verifyAndGetUserInfo(idToken())
        clock.advance(REFETCH_INTERVAL)
        client.verifyAndGetUserInfo(rotatedToken())

        val withinTtl = client.verifyAndGetUserInfo(idToken())
        moveLastJwksFetch(minutesAgo = 61)
        val afterNextCycle = client.verifyAndGetUserInfo(idToken())

        assertThat(listOf(withinTtl.sub, afterNextCycle.sub)).containsOnly(SUB)
    }

    private fun retireKidAfterTtl() {
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        expectJwks(AppleIdTokenFixtures.jwks(ROTATED_KID to ROTATED_KEY))
        client.verifyAndGetUserInfo(idToken())
        moveLastJwksFetch(minutesAgo = 61)
    }

    private fun assertRejected(token: String, expected: AuthErrorCode) {
        val exception = assertThrows<AuthException> { client.verifyAndGetUserInfo(token) }
        assertThat(exception.errorCode).isEqualTo(expected)
    }

    private fun expectJwks(response: ResponseCreator, count: ExpectedCount = ExpectedCount.once()) {
        server.expect(count, requestTo(APPLE_KEYS_URL)).andExpect(method(HttpMethod.GET)).andRespond(response)
    }

    private fun moveLastJwksFetch(minutesAgo: Long) {
        ReflectionTestUtils.setField(client, "cacheTimestamp", LocalDateTime.now(clock).minusMinutes(minutesAgo))
    }

    companion object {
        private const val APPLE_KEYS_URL = "https://appleid.apple.com/auth/keys"
        private const val EVIL_ISSUER = "https://evil.example.com"
        private val MAPPER = Jackson2CompatibleDefaults.jsonMapper()
        private val KEYS = mapOf(KID to SIGNING_KEY, ROTATED_KID to ROTATED_KEY, SPARE_KID to SPARE_KEY)
        private val OAUTH_USER_INFO_FAILED = AuthErrorCode.OAUTH_USER_INFO_FAILED
        private val REFETCH_INTERVAL = Duration.ofSeconds(30)

        @JvmStatic
        fun retiredKidRejections(): List<Arguments> = listOf(
            Arguments.of("만료", Claims(expiresAt = AppleIdTokenFixtures.minutesFromNow(-1)), OAUTH_USER_INFO_FAILED),
            Arguments.of("다른 키로 서명", Claims(signer = ROTATED_KEY.private), OAUTH_USER_INFO_FAILED),
            Arguments.of("exp 없음", Claims(expiresAt = null), OAUTH_USER_INFO_FAILED),
            Arguments.of("sub 없음", Claims(subject = null), OAUTH_USER_INFO_FAILED),
            Arguments.of("발급자가 Apple이 아님", Claims(issuer = EVIL_ISSUER), AuthErrorCode.OAUTH_INVALID_TOKEN)
        )

        private fun jwk(kid: String): Map<String, String> = AppleIdTokenFixtures.jwk(kid, KEYS.getValue(kid))

        private fun idToken(): String = AppleIdTokenFixtures.idToken()

        private fun rotatedToken(): String =
            AppleIdTokenFixtures.idToken(Claims(kid = ROTATED_KID, signer = ROTATED_KEY.private))
    }
}
