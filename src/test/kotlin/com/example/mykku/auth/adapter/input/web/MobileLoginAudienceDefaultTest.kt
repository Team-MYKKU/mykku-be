package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.auth.support.AppleIdTokenFixtures
import com.example.mykku.auth.support.AppleIdTokenFixtures.Claims
import com.example.mykku.auth.support.MobileLoginSuccessGolden
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.member.domain.vo.SocialProvider
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.time.Duration

@DisplayName("모바일 로그인 - 기본 설정에서 응답 본문·외부 요청 수·지연이 지금과 같다 (SEC-02 고정)")
class MobileLoginAudienceDefaultTest : OauthLoginTestSupport() {

    @Autowired
    private lateinit var tokenProvider: TokenProvider

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER", "APPLE"])
    fun `신규 로그인은 제공자 호출 1회로 끝나고 토큰·이메일 값만 다른 NEW_USER 스니펫과 같은 응답을 곧바로 준다`(
        provider: SocialProvider
    ) {
        val email = "${provider.name.lowercase()}-default@example.com"
        val body = OauthProviderFixtures.upstreamBody(provider, SOCIAL_ID, email)
        bindMockServer().expectUpstream(provider, withSuccess(body, MediaType.APPLICATION_JSON))

        val token = OauthProviderFixtures.loginToken(provider, SOCIAL_ID, email)
        val (response, elapsed) = timed { login(provider, token) }

        MobileLoginSuccessGolden.assertNewMemberResponse(response, email)
        assertTokensBelongToNewMember(response, provider)
        assertThat(elapsed).isLessThan(MAX_LATENCY)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("appleAudiences")
    fun `Apple idToken의 aud는 지금 보지 않으므로 어떤 값이든 없든 신규 로그인 응답이 같다`(case: String, claims: Claims) {
        bindMockServer().expectUpstream(SocialProvider.APPLE, AppleIdTokenFixtures.jwks(KID_AND_KEY))

        val response = login(SocialProvider.APPLE, AppleIdTokenFixtures.idToken(claims))

        MobileLoginSuccessGolden.assertNewMemberResponse(response, AppleIdTokenFixtures.EMAIL)
        assertTokensBelongToNewMember(response, SocialProvider.APPLE, AppleIdTokenFixtures.SUB)
    }

    private fun assertTokensBelongToNewMember(
        response: Response,
        provider: SocialProvider,
        socialId: String = SOCIAL_ID
    ) {
        val member = memberJpaRepository.findByProviderAndSocialId(provider, socialId)!!
        assertThat(memberIds()).containsExactly(member.id)
        assertThat(tokenProvider.getMemberIdFromToken(response.path("data.accessToken"))).isEqualTo(member.id)
        assertThat(tokenProvider.isRefreshToken(response.path("data.refreshToken"))).isTrue()
    }

    private fun timed(block: () -> Response): Pair<Response, Duration> {
        val started = System.nanoTime()
        val response = block()
        return response to Duration.ofNanos(System.nanoTime() - started)
    }

    companion object {
        private const val SOCIAL_ID = "79001"
        private val MAX_LATENCY: Duration = Duration.ofSeconds(3)
        private val KID_AND_KEY = AppleIdTokenFixtures.KID to AppleIdTokenFixtures.SIGNING_KEY

        @JvmStatic
        fun appleAudiences(): List<Arguments> = listOf(
            Arguments.of("aud 없음", Claims()),
            Arguments.of("다른 앱 번들 ID 하나(문자열)", Claims(singleAudience = "com.attacker.app")),
            Arguments.of("여러 값(배열)", Claims(audience = listOf("com.attacker.app", "com.other.service")))
        )
    }
}
