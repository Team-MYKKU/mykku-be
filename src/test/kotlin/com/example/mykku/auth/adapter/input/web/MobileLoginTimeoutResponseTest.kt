package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.config.RestClientConfig
import com.example.mykku.auth.support.LocalRequestFactory
import com.example.mykku.auth.support.MobileLoginSnippetGolden
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.util.FullBacklogListener
import com.example.mykku.util.StallingTcpServer
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.time.Duration
import java.util.concurrent.TimeUnit

@Timeout(value = 60, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
@DisplayName("모바일 로그인 - 제공자 연결·읽기 타임아웃 응답은 스니펫 골든과 바이트가 같다 (짧은 타임아웃 팩토리, 127.0.0.1 대역)")
class MobileLoginTimeoutResponseTest : OauthLoginTestSupport() {

    @ParameterizedTest(name = "응답 헤더 없음 - {0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER", "APPLE"])
    fun `제공자가 응답 헤더를 보내지 않으면 읽기 타임아웃 뒤 지금 매핑대로 응답하고 회원을 만들지 않는다`(provider: SocialProvider) {
        StallingTcpServer().use { server ->
            val response = loginThrough(server.port, provider, connect = LONG, read = SHORT)

            MobileLoginSnippetGolden.assertResponseMatches(snippetFor(provider), response)
            await().atMost(LONG).untilAsserted { assertThat(server.acceptedConnections).isEqualTo(1) }
            assertThat(memberIds()).isEmpty()
        }
    }

    @ParameterizedTest(name = "본문 멈춤 - {0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER", "APPLE"])
    fun `제공자 본문이 도중에 멈춰도 읽기 타임아웃 뒤 지금 매핑대로 응답하고 회원을 만들지 않는다`(provider: SocialProvider) {
        StallingTcpServer(STALLED_BODY_HEAD).use { server ->
            val response = loginThrough(server.port, provider, connect = LONG, read = SHORT)

            MobileLoginSnippetGolden.assertResponseMatches(snippetFor(provider), response)
            assertThat(memberIds()).isEmpty()
        }
    }

    @ParameterizedTest(name = "연결 안 됨 - {0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER", "APPLE"])
    fun `제공자에 연결되지 않으면 연결 타임아웃 뒤 지금 매핑대로 응답하고 회원을 만들지 않는다`(provider: SocialProvider) {
        FullBacklogListener().use { listener ->
            val response = loginThrough(listener.port, provider, connect = SHORT, read = LONG)

            MobileLoginSnippetGolden.assertResponseMatches(snippetFor(provider), response)
            assertThat(memberIds()).isEmpty()
        }
    }

    private fun loginThrough(port: Int, provider: SocialProvider, connect: Duration, read: Duration): Response {
        val factory = LocalRequestFactory(RestClientConfig.oauthRequestFactory(connect, read), port)
        useRestClient(restClient.mutate().requestFactory(factory).build())
        return login(provider, OauthProviderFixtures.loginToken(provider, SOCIAL_ID, "timeout@example.com"))
    }

    private fun snippetFor(provider: SocialProvider): String =
        if (provider == SocialProvider.APPLE) {
            MobileLoginSnippetGolden.OAUTH_SERVER_ERROR
        } else {
            MobileLoginSnippetGolden.OAUTH_USER_INFO_FAILED
        }

    private companion object {
        const val SOCIAL_ID = "77001"
        val SHORT: Duration = Duration.ofMillis(300)
        val LONG: Duration = Duration.ofSeconds(10)
        const val STALLED_BODY_HEAD =
            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 100\r\n\r\n{\"id\":"
    }
}
