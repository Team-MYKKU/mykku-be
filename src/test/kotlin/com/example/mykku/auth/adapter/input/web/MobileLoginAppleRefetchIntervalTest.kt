package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.support.AppleIdTokenFixtures
import com.example.mykku.auth.support.AppleIdTokenFixtures.Claims
import com.example.mykku.auth.support.MobileLoginSnippetGolden
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("모바일 로그인 - 캐시에 없는 Apple kid가 JWKS 조회 뒤 30초 안에 다시 오면 조회 없이 503 AU402 스니펫과 같다 (SEC-17)")
class MobileLoginAppleRefetchIntervalTest : OauthLoginTestSupport() {

    @Test
    fun `모르는 kid로 연달아 로그인하면 JWKS는 한 번만 조회하고 두 응답 모두 AU402 스니펫과 바이트가 같다`() {
        bindMockServer().expectUpstream(SocialProvider.APPLE, JWKS)
        val token = AppleIdTokenFixtures.idToken(Claims(kid = AppleIdTokenFixtures.UNKNOWN_KID))

        val first = login(SocialProvider.APPLE, token)
        val second = login(SocialProvider.APPLE, token)

        MobileLoginSnippetGolden.assertResponseMatches(MobileLoginSnippetGolden.OAUTH_SERVER_ERROR, first)
        MobileLoginSnippetGolden.assertResponseMatches(MobileLoginSnippetGolden.OAUTH_SERVER_ERROR, second)
        assertThat(memberIds()).isEmpty()
    }

    private companion object {
        val JWKS = AppleIdTokenFixtures.jwks(AppleIdTokenFixtures.KID to AppleIdTokenFixtures.SIGNING_KEY)
    }
}
