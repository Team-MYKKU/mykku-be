package com.example.mykku.auth.adapter.output.oauth.client

import ch.qos.logback.classic.Level
import com.example.mykku.auth.adapter.output.oauth.audience.OauthAudienceGuard
import com.example.mykku.auth.adapter.output.oauth.dto.AppleUserInfo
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
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.util.LogCapture
import com.example.mykku.config.Jackson2CompatibleDefaults
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.http.HttpMethod
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.web.client.RestClient
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime

@DisplayName("Apple JWKS 퇴역 관측 - 다시 나온 kid는 기록을 지우고, G가 지나도 무효 토큰은 지금 매핑대로이며, 해석이 도중에 실패한 응답은 기록하지 않는다 (SEC-17)")
class AppleRetiredKeyObservationTest {

    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val clock = MutableClock(T0)
    private val client = AppleOauthClient(builder.build(), MAPPER, audienceGuard = REJECTING_AUDIENCE, clock = clock)

    @AfterEach
    fun verifyJwksRequests() {
        server.verify()
    }

    @Test
    fun `빠진 kid가 다음 JWKS에 다시 나오면 기록을 지워 G가 지나도 거절하지 않고 경고하지 않는다`() {
        retireSigningKey(then = AppleIdTokenFixtures.jwks(KID to SIGNING_KEY, ROTATED_KID to ROTATED_KEY))
        moveLastJwksFetch(minutesAgo = 61)
        client.verifyAndGetUserInfo(idToken())
        advanceKeepingCache(SEVEN_DAYS.multipliedBy(2))

        val (result, warnings) = verifyWithWarnings(idToken())

        assertThat(result.sub).isEqualTo(SUB)
        assertThat(warnings).isEmpty()
    }

    @Test
    fun `빠진 지 G가 지난 키라도 만료·발급자 불일치 토큰은 지금 매핑대로 거부하고 경고하지 않는다`() {
        retireSigningKey()
        advanceKeepingCache(SEVEN_DAYS.multipliedBy(2))
        val expired = AppleIdTokenFixtures.idToken(Claims(expiresAt = AppleIdTokenFixtures.minutesFromNow(-1)))
        val foreign = AppleIdTokenFixtures.idToken(Claims(issuer = "https://evil.example.com"))

        val warnings = LogCapture(AppleOauthClient::class.java).use { capture ->
            assertRejected(expired, AuthErrorCode.OAUTH_USER_INFO_FAILED)
            assertRejected(foreign, AuthErrorCode.OAUTH_INVALID_TOKEN)
            capture.messages(Level.WARN)
        }

        assertThat(warnings).isEmpty()
    }

    @Test
    fun `빠진 지 G가 지난 키라도 exp·sub가 없거나 발급 대상이 거부된 토큰은 지금 매핑대로 거부하고 경고하지 않는다`() {
        retireSigningKey()
        advanceKeepingCache(SEVEN_DAYS.multipliedBy(2))
        val noExp = AppleIdTokenFixtures.idToken(Claims(expiresAt = null))
        val noSub = AppleIdTokenFixtures.idToken(Claims(subject = null))
        val rejectedAudience = AppleIdTokenFixtures.idToken(Claims(audience = listOf(REJECTED_AUDIENCE)))

        val warnings = LogCapture(AppleOauthClient::class.java).use { capture ->
            assertRejected(noExp, AuthErrorCode.OAUTH_USER_INFO_FAILED)
            assertRejected(noSub, AuthErrorCode.OAUTH_USER_INFO_FAILED)
            assertRejected(rejectedAudience, AuthErrorCode.OAUTH_INVALID_TOKEN)
            capture.messages(Level.WARN)
        }

        assertThat(warnings).isEmpty()
    }

    @Test
    fun `해석 도중 실패한 JWKS 응답은 빠진 kid를 기록하지 않는다`() {
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        expectJwks(AppleIdTokenFixtures.jwksOfEntries(AppleIdTokenFixtures.jwk(SPARE_KID, SPARE_KEY), brokenKey()))
        client.verifyAndGetUserInfo(idToken())
        moveLastJwksFetch(minutesAgo = 61)

        assertRejected(idToken(), AuthErrorCode.OAUTH_SERVER_ERROR)

        assertThat(retiredKeys().missingSince(KID)).isNull()
    }

    private fun retireSigningKey(then: ResponseCreator? = null) {
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        expectJwks(AppleIdTokenFixtures.jwks(ROTATED_KID to ROTATED_KEY))
        then?.let { expectJwks(it) }
        client.verifyAndGetUserInfo(idToken())
        moveLastJwksFetch(minutesAgo = 61)
        client.verifyAndGetUserInfo(idToken())
        assertThat(retiredKeys().missingSince(KID)).isEqualTo(T0)
    }

    private fun verifyWithWarnings(token: String): Pair<AppleUserInfo, List<String>> =
        LogCapture(AppleOauthClient::class.java).use { capture ->
            client.verifyAndGetUserInfo(token) to capture.messages(Level.WARN)
        }

    private fun assertRejected(token: String, expected: AuthErrorCode) {
        val exception = assertThrows<AuthException> { client.verifyAndGetUserInfo(token) }
        assertThat(exception.errorCode).isEqualTo(expected)
    }

    private fun expectJwks(response: ResponseCreator) {
        server.expect(requestTo(APPLE_KEYS_URL)).andExpect(method(HttpMethod.GET)).andRespond(response)
    }

    private fun moveLastJwksFetch(minutesAgo: Long) {
        ReflectionTestUtils.setField(client, "cacheTimestamp", LocalDateTime.now(clock).minusMinutes(minutesAgo))
    }

    // 캐시 신선도도 주입한 시계로 본다. 퇴역 기간 G만 흐르게 하려고 시계를 옮긴 뒤 캐시 시각을 같이 옮겨 캐시를 그대로 둔다.
    private fun advanceKeepingCache(duration: Duration) {
        clock.advance(duration)
        ReflectionTestUtils.setField(client, "cacheTimestamp", LocalDateTime.now(clock))
    }

    private fun retiredKeys(): RetiredAppleKeys =
        ReflectionTestUtils.getField(client, "retiredKeys") as RetiredAppleKeys

    private fun idToken(): String = AppleIdTokenFixtures.idToken()

    private fun brokenKey(): Map<String, String> = AppleIdTokenFixtures.jwk(ROTATED_KID, ROTATED_KEY) - "n"

    private companion object {
        const val APPLE_KEYS_URL = "https://appleid.apple.com/auth/keys"
        val MAPPER = Jackson2CompatibleDefaults.jsonMapper()
        val T0: Instant = Instant.parse("2026-11-01T00:00:00Z")
        val SEVEN_DAYS: Duration = Duration.ofDays(7)
        const val REJECTED_AUDIENCE = "rejected.audience"
        val REJECTING_AUDIENCE = object : OauthAudienceGuard {
            override fun checkAccessToken(provider: SocialProvider, accessToken: String, userInfoStartedNanos: Long) =
                Unit

            override fun checkAppleAudience(audience: Collection<String>?) {
                if (audience.orEmpty().contains(REJECTED_AUDIENCE)) throw AuthException.oauthInvalidToken()
            }
        }
    }
}
