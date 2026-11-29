package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.support.MobileLoginSnippetGolden
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.http.HttpConnectTimeoutException
import java.net.http.HttpTimeoutException

@DisplayName("모바일 로그인 - 제공자 I/O 실패(타임아웃·연결 실패) 응답은 스니펫 골든과 바이트가 같다")
class MobileLoginIoFailureResponseTest : OauthLoginTestSupport() {

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("failures")
    fun `제공자 호출의 입출력 실패는 지금 매핑대로 스니펫 골든과 같은 응답이고 회원을 만들지 않는다`(
        provider: SocialProvider,
        failure: String,
        snippet: String
    ) {
        bindMockServer().expectUpstream(provider, withException(FAILURES.getValue(failure)))

        val response = login(provider, OauthProviderFixtures.loginToken(provider, "71001", "io@example.com"))

        MobileLoginSnippetGolden.assertResponseMatches(snippet, response)
        assertThat(memberIds()).isEmpty()
    }

    companion object {
        private val FAILURES: Map<String, IOException> = mapOf(
            "읽기 타임아웃(SocketTimeoutException)" to SocketTimeoutException("Read timed out"),
            "연결 거부(ConnectException)" to ConnectException("Connection refused"),
            "요청 타임아웃(HttpTimeoutException)" to HttpTimeoutException("request timed out"),
            "연결 타임아웃(HttpConnectTimeoutException)" to HttpConnectTimeoutException("HTTP connect timed out")
        )

        @JvmStatic
        fun failures(): List<Arguments> = OauthProviderFixtures.SOCIAL_PROVIDERS.flatMap { provider ->
            FAILURES.keys.map { Arguments.of(provider, it, snippetFor(provider)) }
        }

        private fun snippetFor(provider: SocialProvider): String =
            if (provider == SocialProvider.APPLE) {
                MobileLoginSnippetGolden.OAUTH_SERVER_ERROR
            } else {
                MobileLoginSnippetGolden.OAUTH_USER_INFO_FAILED
            }
    }
}
