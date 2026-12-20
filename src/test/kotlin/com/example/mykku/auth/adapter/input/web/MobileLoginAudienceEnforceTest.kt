package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.adapter.output.oauth.OauthFailureCause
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
import com.example.mykku.auth.support.AudienceFixtures.SECOND_GOOGLE_CLIENT
import com.example.mykku.auth.support.MobileLoginSnippetGolden
import com.example.mykku.auth.support.MobileLoginSuccessGolden
import com.example.mykku.auth.support.OauthAudienceTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.auth.support.RootLogCapture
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
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.http.MediaType
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.io.IOException
import java.time.Duration

@DisplayName("모바일 로그인 - 발급 대상 강제 모드는 MyKKU가 아닌 앱의 토큰만 지금 무효 토큰 응답(401 AU203)으로 거부한다 (SEC-02)")
class MobileLoginAudienceEnforceTest : OauthAudienceTestSupport() {

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("allowedTokens")
    fun `허용된 aud·azp·app_id 토큰은 지금과 같은 200 응답이다`(provider: SocialProvider, case: String, tokenInfo: ResponseCreator) {
        enforceAllowList()
        expectTokenInfo(provider, tokenInfo)

        MobileLoginSuccessGolden.assertNewMemberResponse(loginNewMember(provider), emailOf(provider))
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("rejectedTokens")
    fun `MyKKU가 아닌 앱의 토큰과 확인 호출이 무효로 본 토큰은 회원을 만들지 않고 OAUTH_INVALID_TOKEN 스니펫과 같은 401 AU203이다`(
        provider: SocialProvider,
        case: String,
        tokenInfo: ResponseCreator,
        cause: OauthFailureCause
    ) {
        enforceAllowList()
        expectTokenInfo(provider, tokenInfo)

        RootLogCapture().use { logs ->
            val response = loginNewMember(provider)
            MobileLoginSnippetGolden.assertResponseMatches(MobileLoginSnippetGolden.OAUTH_INVALID_TOKEN, response)
            assertThat(logs.lines()).anyMatch { it.contains("AuthException[AU203]") && it.contains(cause.tag) }
            assertThat(logs.warnings(VERIFIER).single()).contains("provider=$provider", "mode=ENFORCE")
            assertNoSecrets(logs)
        }
        assertThat(memberIds()).isEmpty()
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("failOpenLookups")
    fun `확인 호출의 그 밖의 실패는 강제 모드에서도 막지 않고 지금과 같은 200 응답이다`(
        provider: SocialProvider,
        case: String,
        tokenInfo: ResponseCreator,
        expectedReason: String
    ) {
        enforceAllowList()
        expectTokenInfo(provider, tokenInfo)

        RootLogCapture().use { logs ->
            MobileLoginSuccessGolden.assertNewMemberResponse(loginNewMember(provider), emailOf(provider))
            assertThat(logs.warnings(VERIFIER).single()).contains("mode=ENFORCE", expectedReason)
            assertNoSecrets(logs)
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("appleAudiences")
    fun `Apple idToken은 aud 하나라도 허용 목록에 있으면 200이고 목록 밖이거나 없으면 401 AU203이다`(
        case: String,
        claims: Claims,
        accepted: Boolean
    ) {
        enforceAllowList()
        bindMockServer().expectUpstream(SocialProvider.APPLE, AppleIdTokenFixtures.jwks(APPLE_KEY))

        val response = loginAs(SocialProvider.APPLE, AppleIdTokenFixtures.idToken(claims))

        if (accepted) {
            MobileLoginSuccessGolden.assertNewMemberResponse(response, AppleIdTokenFixtures.EMAIL)
            return
        }
        MobileLoginSnippetGolden.assertResponseMatches(MobileLoginSnippetGolden.OAUTH_INVALID_TOKEN, response)
        assertThat(memberIds()).isEmpty()
    }

    @ParameterizedTest(name = "{0} 응답 {1}")
    @MethodSource("userInfoFailures")
    fun `강제 모드에서도 userinfo가 실패하면 확인 호출 없이 지금 매핑 그대로다`(
        provider: SocialProvider,
        failure: String,
        snippet: String
    ) {
        enforceAllowList()
        bindLookupServer().expectNoTokenInfo()
        bindMockServer().expectUpstream(provider, USER_INFO_FAILURES.getValue(failure))

        val response = loginAs(provider, OauthProviderFixtures.ACCESS_TOKEN)

        MobileLoginSnippetGolden.assertResponseMatches(snippet, response)
        assertThat(memberIds()).isEmpty()
    }

    @Test
    fun `세 제공자를 모두 강제해도 Naver 로그인은 확인 호출 없이 지금과 같다`() {
        enforceAllowList()
        bindLookupServer().expectNoTokenInfo()

        val response = loginNewMember(SocialProvider.NAVER)

        MobileLoginSuccessGolden.assertNewMemberResponse(response, emailOf(SocialProvider.NAVER))
    }

    @Test
    fun `강제 모드의 남은 합계 예산이 확인 호출 최대 시간보다 작으면 호출하지 않고 200으로 통과시킨다`() {
        enforceAllowList()
        audienceProperties.enforceBudget = Duration.ofSeconds(7)
        bindLookupServer().expectNoTokenInfo()

        RootLogCapture().use { logs ->
            val response = loginNewMember(SocialProvider.GOOGLE)
            MobileLoginSuccessGolden.assertNewMemberResponse(response, emailOf(SocialProvider.GOOGLE))
            assertThat(logs.warnings(VERIFIER).single()).contains("provider=GOOGLE", "neededMillis=8000")
        }
    }

    private fun enforceAllowList() {
        allow(SocialProvider.GOOGLE, listOf(ALLOWED_GOOGLE_CLIENT, SECOND_GOOGLE_CLIENT), enforce = true)
        allow(SocialProvider.KAKAO, listOf(ALLOWED_KAKAO_APP), enforce = true)
        allow(SocialProvider.APPLE, listOf(ALLOWED_APPLE_AUDIENCE), enforce = true)
    }

    private fun loginNewMember(provider: SocialProvider): Response {
        val body = OauthProviderFixtures.upstreamBody(provider, SOCIAL_ID, emailOf(provider))
        bindMockServer().expectUpstream(provider, withSuccess(body, MediaType.APPLICATION_JSON))
        return loginAs(provider, OauthProviderFixtures.loginToken(provider, SOCIAL_ID, emailOf(provider)))
    }

    private fun expectTokenInfo(provider: SocialProvider, response: ResponseCreator) {
        val server = bindLookupServer()
        if (provider == SocialProvider.GOOGLE) {
            server.expectGoogleTokenInfo(response)
            return
        }
        server.expectKakaoTokenInfo(response)
    }

    private fun assertNoSecrets(logs: RootLogCapture) {
        assertThat(logs.lines()).noneMatch { it.contains(OauthProviderFixtures.ACCESS_TOKEN) }
        assertThat(logs.lines()).noneMatch { it.contains(AudienceFixtures.TOKEN_INFO_EMAIL) }
    }

    private fun emailOf(provider: SocialProvider): String = "${provider.name.lowercase()}-enforce@example.com"

    companion object {
        private const val SOCIAL_ID = "79201"
        private val GOOGLE = SocialProvider.GOOGLE
        private val MIXED_APPLE_AUDIENCES = listOf(OTHER_APPLE_AUDIENCE, ALLOWED_APPLE_AUDIENCE)
        private val KAKAO = SocialProvider.KAKAO
        private val VERIFIER = OauthAudienceVerifier::class.java
        private val APPLE_KEY = AppleIdTokenFixtures.KID to AppleIdTokenFixtures.SIGNING_KEY
        private val NOT_ALLOWED = OauthFailureCause.AUDIENCE_NOT_ALLOWED
        private val TOKEN_REJECTED = OauthFailureCause.AUDIENCE_TOKEN_REJECTED
        private val USER_INFO_FAILURES: Map<String, ResponseCreator> = mapOf(
            "401" to withRawStatus(401),
            "403" to withRawStatus(403),
            "404" to withRawStatus(404),
            "503" to withRawStatus(503),
            "입출력 실패" to withException(IOException("connection reset"))
        )
        private val FAILURE_SNIPPETS = mapOf(
            "401" to MobileLoginSnippetGolden.OAUTH_INVALID_TOKEN,
            "403" to MobileLoginSnippetGolden.OAUTH_ACCESS_DENIED,
            "404" to MobileLoginSnippetGolden.OAUTH_USER_INFO_FAILED,
            "503" to MobileLoginSnippetGolden.OAUTH_SERVER_ERROR,
            "입출력 실패" to MobileLoginSnippetGolden.OAUTH_USER_INFO_FAILED
        )

        @JvmStatic
        fun allowedTokens(): List<Arguments> = listOf(
            Arguments.of(GOOGLE, "aud·azp 허용", google(ALLOWED_GOOGLE_CLIENT, ALLOWED_GOOGLE_CLIENT)),
            Arguments.of(GOOGLE, "aud만 허용", google(SECOND_GOOGLE_CLIENT, OTHER_GOOGLE_CLIENT)),
            Arguments.of(GOOGLE, "azp만 허용", google(OTHER_GOOGLE_CLIENT, ALLOWED_GOOGLE_CLIENT)),
            Arguments.of(KAKAO, "app_id 허용", AudienceFixtures.kakaoTokenInfo(ALLOWED_KAKAO_APP))
        )

        @JvmStatic
        fun rejectedTokens(): List<Arguments> = listOf(
            Arguments.of(GOOGLE, "aud·azp 모두 목록 밖", google(OTHER_GOOGLE_CLIENT, OTHER_GOOGLE_CLIENT), NOT_ALLOWED),
            Arguments.of(GOOGLE, "aud 목록 밖·azp 없음", google(OTHER_GOOGLE_CLIENT, null), NOT_ALLOWED),
            Arguments.of(GOOGLE, "tokeninfo 400", withRawStatus(400), TOKEN_REJECTED),
            Arguments.of(GOOGLE, "tokeninfo 401", withRawStatus(401), TOKEN_REJECTED),
            Arguments.of(KAKAO, "app_id 목록 밖", AudienceFixtures.kakaoTokenInfo(OTHER_KAKAO_APP), NOT_ALLOWED),
            Arguments.of(KAKAO, "access_token_info 401", withRawStatus(401), TOKEN_REJECTED)
        )

        @JvmStatic
        fun failOpenLookups(): List<Arguments> = listOf(403, 404, 429, 500, 503).map {
            Arguments.of(GOOGLE, "tokeninfo $it", withRawStatus(it), "cause=HTTP_$it")
        } + listOf(400, 403, 500).map {
            Arguments.of(KAKAO, "access_token_info $it", withRawStatus(it), "cause=HTTP_$it")
        } + listOf(
            Arguments.of(GOOGLE, "입출력 실패", ioFailure(), "cause=ResourceAccessException"),
            Arguments.of(KAKAO, "입출력 실패", ioFailure(), "cause=ResourceAccessException"),
            Arguments.of(
                GOOGLE, "JSON이 아닌 본문", withSuccess("<html>", MediaType.TEXT_HTML), "cause=StreamReadException"
            ),
            Arguments.of(GOOGLE, "빈 본문", withSuccess(), "cause=EMPTY_BODY"),
            Arguments.of(KAKAO, "JSON 배열 본문", withSuccess("[]", MediaType.APPLICATION_JSON), "cause=NOT_JSON_OBJECT"),
            Arguments.of(GOOGLE, "200인데 aud·azp 없음", google(null, null), "cause=CLAIM_MISSING"),
            Arguments.of(KAKAO, "200인데 app_id 없음", AudienceFixtures.kakaoTokenInfo(null), "cause=CLAIM_MISSING")
        )

        @JvmStatic
        fun appleAudiences(): List<Arguments> = listOf(
            Arguments.of("허용 aud 하나(문자열)", Claims(singleAudience = ALLOWED_APPLE_AUDIENCE), true),
            Arguments.of("여러 aud 중 하나 허용", Claims(audience = MIXED_APPLE_AUDIENCES), true),
            Arguments.of("목록 밖 aud", Claims(singleAudience = OTHER_APPLE_AUDIENCE), false),
            Arguments.of("aud 없음", Claims(), false)
        )

        @JvmStatic
        fun userInfoFailures(): List<Arguments> = listOf(GOOGLE, KAKAO).flatMap { provider ->
            USER_INFO_FAILURES.keys.map { Arguments.of(provider, it, FAILURE_SNIPPETS.getValue(it)) }
        }

        private fun google(aud: String?, azp: String?): ResponseCreator = AudienceFixtures.googleTokenInfo(aud, azp)

        private fun ioFailure(): ResponseCreator = withException(IOException("reset"))
    }
}
