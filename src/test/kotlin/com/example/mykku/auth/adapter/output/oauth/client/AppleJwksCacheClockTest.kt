package com.example.mykku.auth.adapter.output.oauth.client

import com.example.mykku.auth.support.AppleIdTokenFixtures
import com.example.mykku.auth.support.AppleIdTokenFixtures.KID
import com.example.mykku.auth.support.AppleIdTokenFixtures.SIGNING_KEY
import com.example.mykku.auth.support.AppleIdTokenFixtures.SUB
import com.example.mykku.auth.support.MutableClock
import com.example.mykku.config.Jackson2CompatibleDefaults
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpMethod
import org.springframework.test.web.client.ExpectedCount
import org.springframework.test.web.client.ExpectedCount.times
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.web.client.RestClient
import java.time.Duration
import java.time.Instant

@DisplayName("Apple JWKS 캐시 신선도 - 캐시 시각과 만료 판정이 주입한 시계를 따른다 (P33-3, 60분 TTL은 그대로)")
class AppleJwksCacheClockTest {

    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val clock = MutableClock(Instant.parse("2026-11-01T00:00:00Z"))
    private val client = AppleOauthClient(builder.build(), MAPPER, clock = clock)

    @Test
    @DisplayName("받은 뒤 시계가 60분 미만 흐르면 캐시를 쓰고 다시 받지 않는다")
    fun `60분 미만이면 캐시`() {
        expectJwks(times(1))

        client.verifyAndGetUserInfo(AppleIdTokenFixtures.idToken())
        clock.advance(Duration.ofMinutes(60).minusNanos(1))
        val result = client.verifyAndGetUserInfo(AppleIdTokenFixtures.idToken())

        assertThat(result.sub).isEqualTo(SUB)
        server.verify()
    }

    @Test
    @DisplayName("받은 뒤 시계가 60분 흐르면 벽시계와 관계없이 캐시가 지나 다시 받는다")
    fun `60분이면 다시 받는다`() {
        expectJwks(times(2))

        client.verifyAndGetUserInfo(AppleIdTokenFixtures.idToken())
        clock.advance(Duration.ofMinutes(60))
        val result = client.verifyAndGetUserInfo(AppleIdTokenFixtures.idToken())

        assertThat(result.sub).isEqualTo(SUB)
        server.verify()
    }

    private fun expectJwks(count: ExpectedCount) {
        server.expect(count, requestTo(APPLE_KEYS_URL)).andExpect(method(HttpMethod.GET))
            .andRespond(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
    }

    private companion object {
        const val APPLE_KEYS_URL = "https://appleid.apple.com/auth/keys"
        val MAPPER = Jackson2CompatibleDefaults.jsonMapper()
    }
}
