package com.example.mykku.auth.adapter.output.oauth.strategy

import com.example.mykku.auth.adapter.output.oauth.OAuthMemberExtractor
import com.example.mykku.auth.adapter.output.oauth.client.AppleOauthClient
import com.example.mykku.auth.adapter.output.oauth.client.GoogleOauthClient
import com.example.mykku.auth.adapter.output.oauth.client.KakaoOauthClient
import com.example.mykku.auth.adapter.output.oauth.client.NaverOauthClient
import com.example.mykku.auth.adapter.output.oauth.dto.AppleUserInfo
import com.example.mykku.auth.adapter.output.oauth.dto.GoogleUserInfo
import com.example.mykku.auth.adapter.output.oauth.dto.KakaoUserInfo
import com.example.mykku.auth.adapter.output.oauth.dto.NaverUserInfo
import com.example.mykku.auth.adapter.output.oauth.dto.NaverUserResponse
import com.example.mykku.auth.application.dto.OAuthMemberInfo
import com.example.mykku.auth.application.port.output.OAuthMemberInfoPort
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
@DisplayName("제공자별 OAuthMemberInfoPort 어댑터 단위 테스트 (클라이언트 검증 + extractor만)")
class OAuthMemberInfoAdaptersTest {

    @Mock
    private lateinit var googleOauthClient: GoogleOauthClient

    @Mock
    private lateinit var kakaoOauthClient: KakaoOauthClient

    @Mock
    private lateinit var naverOauthClient: NaverOauthClient

    @Mock
    private lateinit var appleOauthClient: AppleOauthClient

    private val extractor = OAuthMemberExtractor()

    @ParameterizedTest(name = "지원 제공자 - {0}")
    @EnumSource(SocialProvider::class)
    fun `각 어댑터는 자기 제공자만 지원한다`(provider: SocialProvider) {
        val supporting = adapters().filterValues { it.supports(provider) }.keys

        assertThat(supporting).isEqualTo(if (provider == SocialProvider.EMAIL) emptySet() else setOf(provider))
    }

    @Test
    fun `Google 어댑터는 받은 토큰으로 Google 클라이언트를 불러 extractor 결과를 돌려준다`() {
        val userInfo = GoogleUserInfo("g-1", "g@example.com", "구글", null, null, "https://g.example.com/p.png", true)
        whenever(googleOauthClient.verifyAndGetUserInfo(TOKEN)).thenReturn(userInfo)

        assertThat(adapter(SocialProvider.GOOGLE).fetchMemberInfo(TOKEN))
            .isEqualTo(OAuthMemberInfo("https://g.example.com/p.png", SocialProvider.GOOGLE, "g-1", "g@example.com"))
    }

    @Test
    fun `Kakao 어댑터는 받은 토큰으로 Kakao 클라이언트를 불러 extractor 결과를 돌려준다`() {
        val userInfo = KakaoUserInfo(3001L, null, null, null)
        whenever(kakaoOauthClient.verifyAndGetUserInfo(TOKEN)).thenReturn(userInfo)

        assertThat(adapter(SocialProvider.KAKAO).fetchMemberInfo(TOKEN))
            .isEqualTo(OAuthMemberInfo("", SocialProvider.KAKAO, "3001", "kakao_3001@kakao.com"))
    }

    @Test
    fun `Naver 어댑터는 받은 토큰으로 Naver 클라이언트를 불러 extractor 결과를 돌려준다`() {
        val userInfo = NaverUserInfo("00", "success", NaverUserResponse(id = "n-1", email = "n@example.com"))
        whenever(naverOauthClient.verifyAndGetUserInfo(TOKEN)).thenReturn(userInfo)

        assertThat(adapter(SocialProvider.NAVER).fetchMemberInfo(TOKEN))
            .isEqualTo(OAuthMemberInfo("", SocialProvider.NAVER, "n-1", "n@example.com"))
    }

    @Test
    fun `Apple 어댑터는 받은 idToken으로 Apple 클라이언트를 불러 extractor 결과를 돌려준다`() {
        whenever(appleOauthClient.verifyAndGetUserInfo(TOKEN)).thenReturn(AppleUserInfo("a-1", null))

        assertThat(adapter(SocialProvider.APPLE).fetchMemberInfo(TOKEN))
            .isEqualTo(OAuthMemberInfo("", SocialProvider.APPLE, "a-1", "apple_a-1@privaterelay.appleid.com"))
    }

    @ParameterizedTest(name = "AuthException 전달 - {0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER", "APPLE"])
    fun `클라이언트가 던진 AuthException은 코드를 바꾸지 않고 그대로 전달한다`(provider: SocialProvider) {
        val failures = listOf(
            AuthException.oauthInvalidToken() to AuthErrorCode.OAUTH_INVALID_TOKEN,
            AuthException.oauthAccessDenied() to AuthErrorCode.OAUTH_ACCESS_DENIED,
            AuthException.oauthUserInfoFailed() to AuthErrorCode.OAUTH_USER_INFO_FAILED,
            AuthException.oauthServerError() to AuthErrorCode.OAUTH_SERVER_ERROR
        )

        failures.forEach { (failure, expectedCode) -> assertPropagated(provider, failure, expectedCode) }
    }

    private fun assertPropagated(provider: SocialProvider, failure: AuthException, expectedCode: AuthErrorCode) {
        stubFailure(provider, failure)

        val thrown = assertThrows<AuthException> { adapter(provider).fetchMemberInfo(TOKEN) }

        assertThat(thrown).isSameAs(failure)
        assertThat(thrown.errorCode).isEqualTo(expectedCode)
    }

    private fun stubFailure(provider: SocialProvider, failure: AuthException) {
        when (provider) {
            SocialProvider.GOOGLE -> doThrow(failure).whenever(googleOauthClient).verifyAndGetUserInfo(TOKEN)
            SocialProvider.KAKAO -> doThrow(failure).whenever(kakaoOauthClient).verifyAndGetUserInfo(TOKEN)
            SocialProvider.NAVER -> doThrow(failure).whenever(naverOauthClient).verifyAndGetUserInfo(TOKEN)
            else -> doThrow(failure).whenever(appleOauthClient).verifyAndGetUserInfo(TOKEN)
        }
    }

    private fun adapter(provider: SocialProvider): OAuthMemberInfoPort = adapters().getValue(provider)

    private fun adapters(): Map<SocialProvider, OAuthMemberInfoPort> = mapOf(
        SocialProvider.GOOGLE to GoogleMemberInfoAdapter(googleOauthClient, extractor),
        SocialProvider.KAKAO to KakaoMemberInfoAdapter(kakaoOauthClient, extractor),
        SocialProvider.NAVER to NaverMemberInfoAdapter(naverOauthClient, extractor),
        SocialProvider.APPLE to AppleMemberInfoAdapter(appleOauthClient, extractor)
    )

    private companion object {
        const val TOKEN = "provider-token"
    }
}
