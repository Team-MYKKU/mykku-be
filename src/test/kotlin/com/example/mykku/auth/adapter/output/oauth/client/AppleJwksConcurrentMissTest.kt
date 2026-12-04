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
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus
import org.springframework.web.client.RestClient
import java.util.concurrent.TimeUnit

@Timeout(value = 60, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
@DisplayName("Apple JWKS 동시 캐시 미스의 요청별 결과 고정 — 먼저 시작한 조회 실패·다음 조회 성공 주입 (SEC-17 고정)")
class AppleJwksConcurrentMissTest {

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
    fun `먼저 시작한 조회가 실패하고 다음 조회가 성공하면 지금처럼 먼저 온 요청은 503 AU402 나중 요청은 200이다`() {
        expectJwks(gate.hold(withRawStatus(500)))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))

        val (first, others) = missTogether(idToken(), idToken())

        assertServerError(first)
        assertThat(others.single().getOrThrow().sub).isEqualTo(SUB)
    }

    @Test
    fun `먼저 시작한 조회만 실패하면 셋 중 먼저 온 요청만 503 AU402이고 나머지 둘은 200이다`() {
        expectJwks(gate.hold(withRawStatus(500)))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))

        val (first, others) = missTogether(idToken(), idToken(), idToken())

        assertServerError(first)
        assertThat(others.map { it.getOrThrow().sub }).containsExactly(SUB, SUB)
    }

    @Test
    fun `조회가 실패·실패·성공 순으로 응답하면 셋 중 둘은 503 AU402 하나는 200이고 먼저 온 요청은 503 AU402다`() {
        expectJwks(gate.hold(withRawStatus(500)))
        expectJwks(withRawStatus(503))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY))

        val (first, others) = missTogether(idToken(), idToken(), idToken())

        assertServerError(first)
        assertThat(others.map { it.isSuccess }).containsExactlyInAnyOrder(true, false)
        others.filter { it.isFailure }.forEach { assertServerError(it) }
    }

    @Test
    fun `먼저 시작한 조회 결과에 없는 새 kid의 요청은 그 뒤 조회의 결과로 검증해 둘 다 200이다`() {
        expectJwks(gate.hold(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY)))
        expectJwks(AppleIdTokenFixtures.jwks(KID to SIGNING_KEY, ROTATED_KID to ROTATED_KEY))

        val rotated = AppleIdTokenFixtures.idToken(Claims(kid = ROTATED_KID, signer = ROTATED_KEY.private))
        val (first, others) = missTogether(idToken(), rotated)

        assertThat(listOf(first.getOrThrow().sub, others.single().getOrThrow().sub)).containsOnly(SUB)
    }

    private fun missTogether(firstToken: String, vararg laterTokens: String): Outcomes {
        val first = ConcurrentCall("apple-jwks-first") { client.verifyAndGetUserInfo(firstToken) }
        gate.awaitArrival()
        val later = laterTokens.mapIndexed { index, token ->
            ConcurrentCall("apple-jwks-later-$index") { client.verifyAndGetUserInfo(token) }
        }
        later.forEach { it.awaitFinishedOrWaiting() }
        gate.release()
        return Outcomes(first.outcome(), later.map { it.outcome() })
    }

    private fun assertServerError(outcome: Result<AppleUserInfo>) {
        val exception = outcome.exceptionOrNull()
        assertThat(exception).isInstanceOf(AuthException::class.java)
        assertThat((exception as AuthException).errorCode).isEqualTo(AuthErrorCode.OAUTH_SERVER_ERROR)
    }

    private fun expectJwks(response: ResponseCreator) {
        server.expect(requestTo(APPLE_KEYS_URL)).andExpect(method(HttpMethod.GET)).andRespond(response)
    }

    private fun idToken(): String = AppleIdTokenFixtures.idToken()

    private data class Outcomes(val first: Result<AppleUserInfo>, val others: List<Result<AppleUserInfo>>)

    private companion object {
        const val APPLE_KEYS_URL = "https://appleid.apple.com/auth/keys"
        val MAPPER = Jackson2CompatibleDefaults.jsonMapper()
    }
}
