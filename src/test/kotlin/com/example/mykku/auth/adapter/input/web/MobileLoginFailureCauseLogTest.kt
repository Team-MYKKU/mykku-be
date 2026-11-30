package com.example.mykku.auth.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.auth.adapter.output.oauth.OauthFailureCause
import com.example.mykku.auth.exception.AuthExceptionHandler
import com.example.mykku.auth.support.AppleIdTokenFixtures
import com.example.mykku.auth.support.AppleIdTokenFixtures.Claims
import com.example.mykku.auth.support.MobileLoginSnippetGolden
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.auth.support.RootLogCapture
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import java.io.IOException

@DisplayName("모바일 로그인 - OAuth 실패 원인 태그는 예외 처리기 로그에만 남고 응답 바이트는 스니펫 그대로다 (BUG-09)")
class MobileLoginFailureCauseLogTest : OauthLoginTestSupport() {

    @Test
    fun `Apple kid 불일치는 503 AU402 스니펫 그대로이고 처리기 ERROR 로그로 조회 실패와 구분된다`() {
        bindMockServer().expectUpstream(SocialProvider.APPLE, JWKS)
        val token = AppleIdTokenFixtures.idToken(Claims(kid = AppleIdTokenFixtures.UNKNOWN_KID))

        val errors = handlerLogs(Level.ERROR) {
            val response = login(SocialProvider.APPLE, token)
            MobileLoginSnippetGolden.assertResponseMatches(MobileLoginSnippetGolden.OAUTH_SERVER_ERROR, response)
        }

        assertThat(errors.single()).startsWith("AuthException[AU402]: ").contains(OauthFailureCause.KID_NOT_FOUND.tag)
    }

    @Test
    fun `Google 입출력 실패는 400 AU101 스니펫 그대로이고 처리기 WARN 로그에 UPSTREAM_IO 태그만 더해지며 토큰은 없다`() {
        bindMockServer().expectUpstream(SocialProvider.GOOGLE, withException(IOException("connection reset")))

        RootLogCapture().use { logs ->
            val warnings = handlerLogs(Level.WARN) {
                val response = login(SocialProvider.GOOGLE, OauthProviderFixtures.ACCESS_TOKEN)
                MobileLoginSnippetGolden.assertResponseMatches(USER_INFO_FAILED, response)
            }

            assertThat(warnings.single()).startsWith("AuthException[AU101]: ")
            assertThat(warnings.single()).contains(OauthFailureCause.UPSTREAM_IO.tag)
            assertThat(logs.lines()).noneMatch { it.contains(OauthProviderFixtures.ACCESS_TOKEN) }
        }
    }

    @Test
    fun `만료된 Apple idToken은 400 AU101 스니펫 그대로이고 처리기 WARN 로그에 TOKEN_INVALID 태그가 더해진다`() {
        bindMockServer().expectUpstream(SocialProvider.APPLE, JWKS)
        val token = AppleIdTokenFixtures.idToken(Claims(expiresAt = AppleIdTokenFixtures.minutesFromNow(-1)))

        val warnings = handlerLogs(Level.WARN) {
            val response = login(SocialProvider.APPLE, token)
            MobileLoginSnippetGolden.assertResponseMatches(MobileLoginSnippetGolden.OAUTH_USER_INFO_FAILED, response)
        }

        assertThat(warnings.single()).startsWith("AuthException[AU101]: ").contains(OauthFailureCause.TOKEN_INVALID.tag)
        assertThat(warnings.single()).doesNotContain(AppleIdTokenFixtures.EMAIL)
    }

    private fun handlerLogs(level: Level, block: () -> Unit): List<String> =
        LogCapture(AuthExceptionHandler::class.java).use { capture ->
            block()
            capture.messages(level)
        }

    private companion object {
        const val USER_INFO_FAILED = MobileLoginSnippetGolden.OAUTH_USER_INFO_FAILED
        val JWKS = AppleIdTokenFixtures.jwks(AppleIdTokenFixtures.KID to AppleIdTokenFixtures.SIGNING_KEY)
    }
}
