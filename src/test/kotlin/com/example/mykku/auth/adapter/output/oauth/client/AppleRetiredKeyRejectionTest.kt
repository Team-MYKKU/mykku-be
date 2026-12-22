package com.example.mykku.auth.adapter.output.oauth.client

import ch.qos.logback.classic.Level
import com.example.mykku.auth.config.AppleJwksProperties
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.auth.support.AppleIdTokenFixtures
import com.example.mykku.auth.support.AppleIdTokenFixtures.KID
import com.example.mykku.auth.support.AppleIdTokenFixtures.ROTATED_KEY
import com.example.mykku.auth.support.AppleIdTokenFixtures.ROTATED_KID
import com.example.mykku.auth.support.AppleIdTokenFixtures.SIGNING_KEY
import com.example.mykku.auth.support.AppleIdTokenFixtures.SUB
import com.example.mykku.auth.support.MutableClock
import com.example.mykku.config.Jackson2CompatibleDefaults
import com.example.mykku.util.LogCapture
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

@DisplayName("Apple 퇴역 키 거절 - JWKS에서 빠진 지 G(7일)가 지난 키로 서명된 유효 토큰은 503 AU402로 거절한다 (SEC-17)")
class AppleRetiredKeyRejectionTest {

    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val clock = MutableClock(T0)
    private val properties = AppleJwksProperties()
    private val client = AppleOauthClient(builder.build(), MAPPER, clock = clock, jwksProperties = properties)

    @AfterEach
    fun verifyJwksRequests() {
        server.verify()
    }

    @Test
    fun `빠진 지 G가 지난 키로 서명된 유효 토큰은 503 AU402이고 kid·빠진 시각·G를 WARN으로 남긴다`() {
        retireSigningKey()
        advanceKeepingCache(SEVEN_DAYS)

        val (exception, warnings) = LogCapture(AppleOauthClient::class.java).use { capture ->
            assertThrows<AuthException> { client.verifyAndGetUserInfo(AppleIdTokenFixtures.idToken()) } to
                capture.messages(Level.WARN)
        }

        assertThat(exception.errorCode).isEqualTo(AuthErrorCode.OAUTH_SERVER_ERROR)
        assertThat(exception.message).contains(RETIRED_TAG).doesNotContain(KID)
        assertThat(warnings.single()).contains("kid=$KID", "missingSince=$T0", "rejectAfter=$SEVEN_DAYS")
    }

    @Test
    fun `빠진 지 G가 안 된 키로 서명된 유효 토큰은 지금처럼 200이고 경고하지 않는다`() {
        retireSigningKey()
        advanceKeepingCache(SEVEN_DAYS.minusSeconds(1))

        val warnings = LogCapture(AppleOauthClient::class.java).use { capture ->
            assertThat(client.verifyAndGetUserInfo(AppleIdTokenFixtures.idToken()).sub).isEqualTo(SUB)
            capture.messages(Level.WARN)
        }

        assertThat(warnings).isEmpty()
    }

    @Test
    fun `G는 oauth apple-jwks retired-key-reject-after 설정 값을 따른다`() {
        properties.retiredKeyRejectAfter = Duration.ofDays(1)
        retireSigningKey()
        advanceKeepingCache(Duration.ofDays(1).minusSeconds(1))
        assertThat(client.verifyAndGetUserInfo(AppleIdTokenFixtures.idToken()).sub).isEqualTo(SUB)

        advanceKeepingCache(Duration.ofSeconds(1))

        val exception = assertThrows<AuthException> { client.verifyAndGetUserInfo(AppleIdTokenFixtures.idToken()) }
        assertThat(exception.errorCode).isEqualTo(AuthErrorCode.OAUTH_SERVER_ERROR)
    }

    @Test
    fun `G 설정이 0 이하이면 기본 7일을 쓴다`() {
        properties.retiredKeyRejectAfter = Duration.ZERO
        retireSigningKey()
        advanceKeepingCache(SEVEN_DAYS.minusSeconds(1))
        assertThat(client.verifyAndGetUserInfo(AppleIdTokenFixtures.idToken()).sub).isEqualTo(SUB)

        advanceKeepingCache(Duration.ofSeconds(1))

        val exception = assertThrows<AuthException> { client.verifyAndGetUserInfo(AppleIdTokenFixtures.idToken()) }
        assertThat(exception.errorCode).isEqualTo(AuthErrorCode.OAUTH_SERVER_ERROR)
    }

    private fun retireSigningKey() {
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        expectJwks(AppleIdTokenFixtures.jwks(ROTATED_KID to ROTATED_KEY))
        client.verifyAndGetUserInfo(AppleIdTokenFixtures.idToken())
        ReflectionTestUtils.setField(client, "cacheTimestamp", LocalDateTime.now(clock).minusMinutes(61))
        client.verifyAndGetUserInfo(AppleIdTokenFixtures.idToken())
    }

    private fun advanceKeepingCache(duration: Duration) {
        clock.advance(duration)
        ReflectionTestUtils.setField(client, "cacheTimestamp", LocalDateTime.now(clock))
    }

    private fun expectJwks(response: ResponseCreator) {
        server.expect(requestTo(APPLE_KEYS_URL)).andExpect(method(HttpMethod.GET)).andRespond(response)
    }

    private companion object {
        const val APPLE_KEYS_URL = "https://appleid.apple.com/auth/keys"
        const val RETIRED_TAG = "cause=KID_RETIRED"
        val MAPPER = Jackson2CompatibleDefaults.jsonMapper()
        val T0: Instant = Instant.parse("2026-11-01T00:00:00Z")
        val SEVEN_DAYS: Duration = Duration.ofDays(7)
    }
}
