package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.adapter.output.oauth.audience.OauthAudienceVerifier
import com.example.mykku.auth.support.AppleIdTokenFixtures
import com.example.mykku.auth.support.AppleIdTokenFixtures.Claims
import com.example.mykku.auth.support.AudienceFixtures
import com.example.mykku.auth.support.AudienceFixtures.ALLOWED_APPLE_AUDIENCE
import com.example.mykku.auth.support.AudienceFixtures.ALLOWED_GOOGLE_CLIENT
import com.example.mykku.auth.support.AudienceFixtures.ALLOWED_KAKAO_APP
import com.example.mykku.auth.support.AudienceFixtures.OTHER_APPLE_AUDIENCE
import com.example.mykku.auth.support.AudienceFixtures.OTHER_GOOGLE_CLIENT
import com.example.mykku.auth.support.AudienceFixtures.OTHER_KAKAO_APP
import com.example.mykku.auth.support.AudienceFixtures.USER_AGENT
import com.example.mykku.auth.support.MobileLoginSnippetGolden
import com.example.mykku.auth.support.MobileLoginSuccessGolden
import com.example.mykku.auth.support.OauthAudienceTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.auth.support.RootLogCapture
import com.example.mykku.auth.support.UpstreamGate
import com.example.mykku.auth.support.expectGoogleTokenInfo
import com.example.mykku.auth.support.expectKakaoTokenInfo
import com.example.mykku.auth.support.expectNoTokenInfo
import com.example.mykku.member.domain.vo.SocialProvider
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.http.MediaType
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.io.IOException
import java.time.Duration

@DisplayName("모바일 로그인 - 발급 대상 검사 기본 설정·관찰 모드는 응답을 바꾸지 않고 요청 밖에서 로그만 남긴다 (SEC-02)")
class MobileLoginAudienceObserveTest : OauthAudienceTestSupport() {

    @ParameterizedTest(name = "실제 기본값 - {0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "APPLE"])
    fun `실제 기본값(빈 허용 목록·enforce false) 그대로면 확인 호출·관찰 작업 없이 지금 응답 그대로다`(provider: SocialProvider) {
        with(audienceProperties) {
            val lists = listOf(google.allowedClientIds, kakao.allowedAppIds, apple.allowedAudiences)
            assertThat(lists).allMatch { it.isEmpty() }
            assertThat(listOf(google.enforce, kakao.enforce, apple.enforce)).containsOnly(false)
        }

        assertLoginWithoutAudienceCheck(provider)
    }

    @ParameterizedTest(name = "enforce만 켬 - {0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "APPLE"])
    fun `기본 설정은 enforce를 켜도 허용 목록이 비어 있으면 확인 호출·관찰 작업 없이 지금 응답 그대로다`(provider: SocialProvider) {
        audienceProperties.google.enforce = true
        audienceProperties.kakao.enforce = true
        audienceProperties.apple.enforce = true

        assertLoginWithoutAudienceCheck(provider)
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("observedMismatches")
    fun `관찰 모드의 목록 밖 Google·Kakao 토큰은 200 그대로이고 응답 뒤 관찰 작업이 목록 밖 값과 User-Agent만 남긴다`(
        provider: SocialProvider,
        case: String,
        tokenInfo: ResponseCreator,
        expectedValues: String
    ) {
        allowListed(provider, enforce = false)
        expectTokenInfo(provider, tokenInfo)
        val completed = completedObservations()

        RootLogCapture().use { logs ->
            MobileLoginSuccessGolden.assertNewMemberResponse(loginNewMember(provider), emailOf(provider))
            awaitObservations(completed, 1)
            assertThat(logs.warnings(VERIFIER).single())
                .contains("provider=$provider", "mode=OBSERVE", expectedValues, "userAgent=$USER_AGENT")
            assertNoSecrets(logs)
        }
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("observedFailures")
    fun `관찰 모드에서 확인 호출이 토큰 무효·서버 오류·입출력 실패여도 200 그대로이고 원인만 남긴다`(
        provider: SocialProvider,
        case: String,
        tokenInfo: ResponseCreator,
        expectedReason: String
    ) {
        allowListed(provider, enforce = false)
        expectTokenInfo(provider, tokenInfo)
        val completed = completedObservations()

        RootLogCapture().use { logs ->
            MobileLoginSuccessGolden.assertNewMemberResponse(loginNewMember(provider), emailOf(provider))
            awaitObservations(completed, 1)
            assertThat(logs.warnings(VERIFIER).single()).contains("mode=OBSERVE", expectedReason)
            assertNoSecrets(logs)
        }
    }

    @ParameterizedTest(name = "관찰 허용 토큰 - {0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO"])
    fun `관찰 모드의 허용된 토큰은 200 그대로이고 관찰 로그를 남기지 않는다`(provider: SocialProvider) {
        allowListed(provider, enforce = false)
        expectTokenInfo(provider, allowedTokenInfo(provider))
        val completed = completedObservations()

        RootLogCapture().use { logs ->
            MobileLoginSuccessGolden.assertNewMemberResponse(loginNewMember(provider), emailOf(provider))
            awaitObservations(completed, 1)
            assertNoVerifierWarning(logs)
        }
    }

    @ParameterizedTest(name = "관찰 확인 호출 멈춤 - {0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO"])
    fun `관찰 모드의 확인 호출이 멈춰 있어도 로그인 응답은 그 호출을 기다리지 않고 먼저 온다`(provider: SocialProvider) {
        val gate = UpstreamGate()
        allowListed(provider, enforce = false)
        expectTokenInfo(provider, gate.hold(allowedTokenInfo(provider)))
        try {
            val started = System.nanoTime()
            val response = loginNewMember(provider)
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(NOT_WAITING)
            MobileLoginSuccessGolden.assertNewMemberResponse(response, emailOf(provider))
            gate.awaitArrival()
        } finally {
            gate.release()
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("appleObservations")
    fun `관찰 모드의 Apple aud는 요청 안에서 비교만 하고 목록 밖이거나 없어도 200 그대로 로그만 남긴다`(
        case: String,
        claims: Claims,
        expectedValues: String
    ) {
        allowListed(SocialProvider.APPLE, enforce = false)
        bindMockServer().expectUpstream(SocialProvider.APPLE, AppleIdTokenFixtures.jwks(APPLE_KEY))
        val submitted = submittedObservations()

        RootLogCapture().use { logs ->
            val response = loginAs(SocialProvider.APPLE, AppleIdTokenFixtures.idToken(claims))
            MobileLoginSuccessGolden.assertNewMemberResponse(response, AppleIdTokenFixtures.EMAIL)
            assertThat(logs.warnings(VERIFIER).single())
                .contains("provider=APPLE", "mode=OBSERVE", expectedValues, "userAgent=$USER_AGENT")
        }
        assertThat(submittedObservations()).isEqualTo(submitted)
    }

    @Test
    fun `관찰 모드의 Apple aud가 허용 목록에 있으면 로그를 남기지 않는다`() {
        allowListed(SocialProvider.APPLE, enforce = false)
        bindMockServer().expectUpstream(SocialProvider.APPLE, AppleIdTokenFixtures.jwks(APPLE_KEY))

        RootLogCapture().use { logs ->
            val token = AppleIdTokenFixtures.idToken(Claims(singleAudience = ALLOWED_APPLE_AUDIENCE))
            val response = loginAs(SocialProvider.APPLE, token)
            MobileLoginSuccessGolden.assertNewMemberResponse(response, AppleIdTokenFixtures.EMAIL)
            assertNoVerifierWarning(logs)
        }
    }

    @ParameterizedTest(name = "{0} 응답 {1} -> {2}")
    @MethodSource("userInfoFailures")
    fun `관찰 모드에서도 userinfo가 실패하면 확인 호출·관찰 작업 없이 지금 매핑 그대로다`(
        provider: SocialProvider,
        failure: String,
        snippet: String
    ) {
        allowListed(provider, enforce = false)
        bindLookupServer().expectNoTokenInfo()
        bindMockServer().expectUpstream(provider, USER_INFO_FAILURES.getValue(failure))
        val submitted = submittedObservations()

        val response = loginAs(provider, OauthProviderFixtures.ACCESS_TOKEN)

        MobileLoginSnippetGolden.assertResponseMatches(snippet, response)
        assertThat(submittedObservations()).isEqualTo(submitted)
        assertThat(memberIds()).isEmpty()
    }

    private fun assertLoginWithoutAudienceCheck(provider: SocialProvider) {
        bindLookupServer().expectNoTokenInfo()
        val submitted = submittedObservations()

        val response = RootLogCapture().use { logs -> loginNewMember(provider).also { assertNoVerifierWarning(logs) } }

        MobileLoginSuccessGolden.assertNewMemberResponse(response, emailOf(provider))
        awaitObserverIdle()
        assertThat(submittedObservations()).isEqualTo(submitted)
    }

    private fun loginNewMember(provider: SocialProvider): Response {
        val body = OauthProviderFixtures.upstreamBody(provider, SOCIAL_ID, emailOf(provider))
        bindMockServer().expectUpstream(provider, withSuccess(body, MediaType.APPLICATION_JSON))
        return loginAs(provider, OauthProviderFixtures.loginToken(provider, SOCIAL_ID, emailOf(provider)))
    }

    private fun allowListed(provider: SocialProvider, enforce: Boolean) {
        allow(provider, ALLOWED_VALUES.getValue(provider), enforce)
    }

    private fun expectTokenInfo(provider: SocialProvider, response: ResponseCreator) {
        val server = bindLookupServer()
        if (provider == SocialProvider.GOOGLE) {
            server.expectGoogleTokenInfo(response)
            return
        }
        server.expectKakaoTokenInfo(response)
    }

    private fun allowedTokenInfo(provider: SocialProvider): ResponseCreator =
        if (provider == SocialProvider.GOOGLE) {
            AudienceFixtures.googleTokenInfo(ALLOWED_GOOGLE_CLIENT, ALLOWED_GOOGLE_CLIENT)
        } else {
            AudienceFixtures.kakaoTokenInfo(ALLOWED_KAKAO_APP)
        }

    private fun assertNoVerifierWarning(logs: RootLogCapture) {
        assertThat(logs.warnings(VERIFIER)).isEmpty()
    }

    private fun assertNoSecrets(logs: RootLogCapture) {
        assertThat(logs.lines()).noneMatch { it.contains(OauthProviderFixtures.ACCESS_TOKEN) }
        assertThat(logs.lines()).noneMatch { it.contains(AudienceFixtures.TOKEN_INFO_EMAIL) }
    }

    private fun emailOf(provider: SocialProvider): String = "${provider.name.lowercase()}-observe@example.com"

    companion object {
        private const val SOCIAL_ID = "79101"
        private val VERIFIER = OauthAudienceVerifier::class.java
        private val NOT_WAITING: Duration = Duration.ofSeconds(5)
        private val APPLE_KEY = AppleIdTokenFixtures.KID to AppleIdTokenFixtures.SIGNING_KEY
        private val CHECKED_REMOTELY = listOf(SocialProvider.GOOGLE, SocialProvider.KAKAO)
        private val ALLOWED_VALUES = mapOf(
            SocialProvider.GOOGLE to listOf(ALLOWED_GOOGLE_CLIENT),
            SocialProvider.KAKAO to listOf(ALLOWED_KAKAO_APP),
            SocialProvider.APPLE to listOf(ALLOWED_APPLE_AUDIENCE)
        )
        private val USER_INFO_FAILURES: Map<String, ResponseCreator> = mapOf(
            "401" to withRawStatus(401),
            "403" to withRawStatus(403),
            "400" to withRawStatus(400),
            "500" to withRawStatus(500),
            "입출력 실패" to withException(IOException("connection reset"))
        )
        private val FAILURE_SNIPPETS = mapOf(
            "401" to MobileLoginSnippetGolden.OAUTH_INVALID_TOKEN,
            "403" to MobileLoginSnippetGolden.OAUTH_ACCESS_DENIED,
            "400" to MobileLoginSnippetGolden.OAUTH_USER_INFO_FAILED,
            "500" to MobileLoginSnippetGolden.OAUTH_SERVER_ERROR,
            "입출력 실패" to MobileLoginSnippetGolden.OAUTH_USER_INFO_FAILED
        )

        @JvmStatic
        fun observedMismatches(): List<Arguments> = listOf(
            Arguments.of(
                SocialProvider.GOOGLE, "aud·azp 모두 목록 밖",
                AudienceFixtures.googleTokenInfo(OTHER_GOOGLE_CLIENT, OTHER_GOOGLE_CLIENT),
                "values=aud=$OTHER_GOOGLE_CLIENT, azp=$OTHER_GOOGLE_CLIENT"
            ),
            Arguments.of(
                SocialProvider.GOOGLE, "aud만 목록 밖·azp 없음",
                AudienceFixtures.googleTokenInfo(OTHER_GOOGLE_CLIENT, null), "values=aud=$OTHER_GOOGLE_CLIENT, azp=-"
            ),
            Arguments.of(
                SocialProvider.KAKAO, "app_id 목록 밖",
                AudienceFixtures.kakaoTokenInfo(OTHER_KAKAO_APP), "app_id=$OTHER_KAKAO_APP"
            )
        )

        @JvmStatic
        fun observedFailures(): List<Arguments> = googleObservedFailures() + kakaoObservedFailures()

        private fun googleObservedFailures(): List<Arguments> = listOf(
            Arguments.of(SocialProvider.GOOGLE, "tokeninfo 400", withRawStatus(400), "result=status=400"),
            Arguments.of(SocialProvider.GOOGLE, "tokeninfo 401", withRawStatus(401), "result=status=401"),
            Arguments.of(SocialProvider.GOOGLE, "tokeninfo 500", withRawStatus(500), "cause=HTTP_500"),
            Arguments.of(
                SocialProvider.GOOGLE, "tokeninfo 입출력 실패",
                withException(IOException("reset")), "cause=ResourceAccessException"
            ),
            Arguments.of(
                SocialProvider.GOOGLE, "tokeninfo 200인데 aud·azp 없음",
                AudienceFixtures.googleTokenInfo(null, null), "cause=CLAIM_MISSING"
            )
        )

        private fun kakaoObservedFailures(): List<Arguments> = listOf(
            Arguments.of(SocialProvider.KAKAO, "access_token_info 401", withRawStatus(401), "result=status=401"),
            Arguments.of(SocialProvider.KAKAO, "access_token_info 429", withRawStatus(429), "cause=HTTP_429"),
            Arguments.of(
                SocialProvider.KAKAO, "access_token_info 200인데 app_id 없음",
                AudienceFixtures.kakaoTokenInfo(null), "cause=CLAIM_MISSING"
            )
        )

        @JvmStatic
        fun appleObservations(): List<Arguments> = listOf(
            Arguments.of("다른 앱", Claims(singleAudience = OTHER_APPLE_AUDIENCE), "values=aud=[$OTHER_APPLE_AUDIENCE]"),
            Arguments.of("aud 없음", Claims(), "values=aud=[]")
        )

        @JvmStatic
        fun userInfoFailures(): List<Arguments> = CHECKED_REMOTELY.flatMap { provider ->
            USER_INFO_FAILURES.keys.map { Arguments.of(provider, it, FAILURE_SNIPPETS.getValue(it)) }
        }
    }
}
