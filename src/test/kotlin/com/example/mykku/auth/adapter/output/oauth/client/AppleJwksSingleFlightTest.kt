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
import java.util.concurrent.TimeUnit

@Timeout(value = 60, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
@DisplayName("Apple JWKS single-flight - 동시 캐시 미스는 조회 하나를 함께 쓰고 결과는 각자 조회한 경우와 같다 (SEC-17)")
class AppleJwksSingleFlightTest {

    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val client = AppleOauthClient(builder.build(), MAPPER)
    private val gate = UpstreamGate()

    @AfterEach
    fun releaseAndVerify() {
        gate.release()
        server.verify()
    }

    @Test
    fun `동시에 캐시를 놓친 세 요청은 진행 중인 JWKS 조회 한 번을 함께 쓰고 모두 200이다`() {
        expectJwks(gate.hold(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY)))

        val outcomes = missTogether(idToken(), idToken(), idToken())

        assertThat(outcomes.map { it.getOrThrow().sub }).containsOnly(SUB)
    }

    @Test
    fun `함께 기다린 조회가 실패하면 기다리던 요청은 각자 한 번 더 조회해 지금처럼 앞 요청만 503 AU402다`() {
        expectJwks(gate.hold(withRawStatus(500)))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY), ExpectedCount.times(2))

        val outcomes = missTogether(idToken(), idToken(), idToken())

        assertServerError(outcomes.first())
        assertThat(outcomes.drop(1).map { it.getOrThrow().sub }).containsOnly(SUB)
    }

    @Test
    fun `도착 전에 시작된 조회 결과에 kid가 없으면 그 뒤 조회를 기다려 직렬로 처리한 결과와 같은 200이다`() {
        expectJwks(gate.hold(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY)))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY, ROTATED_KID to ROTATED_KEY))

        val outcomes = missTogether(idToken(), rotatedToken())

        assertThat(outcomes.map { it.getOrThrow().sub }).containsOnly(SUB)
    }

    @Test
    fun `도착 뒤에 시작된 조회에도 kid가 없으면 다시 조회하지 않고 지금처럼 503 AU402다`() {
        expectJwks(gate.hold(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY)))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))

        val outcomes = missTogether(idToken(), rotatedToken())

        assertThat(outcomes.first().getOrThrow().sub).isEqualTo(SUB)
        assertServerError(outcomes.last())
    }

    @Test
    fun `진행 중인 조회가 없을 때 직접 조회한 요청은 결과에 kid가 없으면 한 번만 조회하고 503 AU402다`() {
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))

        val outcome = runCatching { client.verifyAndGetUserInfo(rotatedToken()) }

        assertServerError(outcome)
    }

    private fun missTogether(firstToken: String, vararg laterTokens: String): List<Result<AppleUserInfo>> {
        val first = ConcurrentCall("apple-flight-first") { client.verifyAndGetUserInfo(firstToken) }
        gate.awaitArrival()
        val later = laterTokens.mapIndexed { index, token ->
            ConcurrentCall("apple-flight-later-$index") { client.verifyAndGetUserInfo(token) }
        }
        later.forEach { it.awaitWaitingForSharedFetch() }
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
    }
}
