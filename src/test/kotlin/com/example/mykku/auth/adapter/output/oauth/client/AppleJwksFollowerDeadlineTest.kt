package com.example.mykku.auth.adapter.output.oauth.client

import com.example.mykku.auth.adapter.output.oauth.dto.AppleUserInfo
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
import org.springframework.test.web.client.ExpectedCount
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus
import org.springframework.web.client.RestClient
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

@Timeout(value = 60, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
@DisplayName("Apple JWKS single-flight - 함께 기다린 조회가 실패하면 도착 뒤 유예 시간 안에서만 다시 조회해 대기가 조회 한 번 몫을 넘지 않는다 (SEC-17)")
class AppleJwksFollowerDeadlineTest {

    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val clock = MutableClock(Instant.now())
    private val client = AppleOauthClient(builder.build(), MAPPER, clock = clock)
    private val gate = UpstreamGate()

    @AfterEach
    fun releaseAndVerify() {
        gate.release()
        server.verify()
    }

    @Test
    fun `함께 기다린 조회가 유예 시간보다 늦게 실패하면 기다리던 요청은 다시 조회하지 않고 모두 503 AU402다`() {
        expectJwks(gate.hold(withRawStatus(500)))

        val outcomes = missTogether(BEYOND_GRACE, idToken(), idToken(), idToken())

        assertThat(outcomes).allSatisfy { assertServerError(it) }
    }

    @Test
    fun `함께 기다린 조회가 유예 시간 안에 실패하면 기다리던 요청은 지금처럼 각자 한 번 더 조회해 200이다`() {
        expectJwks(gate.hold(withRawStatus(500)))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY), ExpectedCount.times(2))

        val outcomes = missTogether(WITHIN_GRACE, idToken(), idToken(), idToken())

        assertServerError(outcomes.first())
        assertThat(outcomes.drop(1).map { it.getOrThrow().sub }).containsOnly(SUB)
    }

    @Test
    fun `도착 전에 시작된 조회가 성공했는데 kid가 없으면 유예 시간 안이라도 다음 조회 없이 503 AU402다`() {
        expectJwks(gate.hold(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY)))

        val outcomes = missTogether(WITHIN_GRACE, idToken(), rotatedToken())

        assertThat(outcomes.first().getOrThrow().sub).isEqualTo(SUB)
        assertServerError(outcomes.last())
    }

    private fun missTogether(
        waited: Duration,
        firstToken: String,
        vararg laterTokens: String
    ): List<Result<AppleUserInfo>> {
        val first = ConcurrentCall("apple-deadline-first") { client.verifyAndGetUserInfo(firstToken) }
        gate.awaitArrival()
        val later = laterTokens.mapIndexed { index, token ->
            ConcurrentCall("apple-deadline-later-$index") { client.verifyAndGetUserInfo(token) }
        }
        later.forEach { it.awaitWaitingForSharedFetch() }
        clock.advance(waited)
        gate.release()
        return listOf(first.outcome()) + later.map { it.outcome() }
    }

    private fun assertServerError(outcome: Result<AppleUserInfo>) {
        val exception = outcome.exceptionOrNull()
        assertThat(exception).isInstanceOf(AuthException::class.java)
        assertThat((exception as AuthException).errorCode).isEqualTo(AuthErrorCode.OAUTH_SERVER_ERROR)
    }

    private fun expectJwks(response: ResponseCreator, count: ExpectedCount = ExpectedCount.once()) {
        server.expect(count, requestTo(APPLE_KEYS_URL)).andExpect(method(HttpMethod.GET)).andRespond(response)
    }

    private fun idToken(): String = AppleIdTokenFixtures.idToken()

    private fun rotatedToken(): String =
        AppleIdTokenFixtures.idToken(Claims(kid = ROTATED_KID, signer = ROTATED_KEY.private))

    private companion object {
        const val APPLE_KEYS_URL = "https://appleid.apple.com/auth/keys"
        val MAPPER = Jackson2CompatibleDefaults.jsonMapper()
        val WITHIN_GRACE: Duration = Duration.ofMillis(1_500)
        val BEYOND_GRACE: Duration = Duration.ofSeconds(3)
    }
}
