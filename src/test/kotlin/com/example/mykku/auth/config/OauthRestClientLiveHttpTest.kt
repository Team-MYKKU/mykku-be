package com.example.mykku.auth.config

import com.example.mykku.auth.support.LocalRequestFactory
import com.example.mykku.auth.support.MobileLoginSnippetGolden
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.util.LocalHttpServer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType

@DisplayName("OAuth RestClient 빈의 실제 JDK HttpClient 경로 고정 (127.0.0.1 제공자 대역)")
class OauthRestClientLiveHttpTest : OauthLoginTestSupport() {

    private lateinit var upstream: LocalHttpServer

    @BeforeEach
    fun routeOauthClientsToLocalServer() {
        upstream = LocalHttpServer()
        val localFactory = LocalRequestFactory(beanRequestFactory(), upstream.port)
        useRestClient(restClient.mutate().requestFactory(localFactory).build())
    }

    @AfterEach
    fun closeLocalServer() {
        upstream.close()
    }

    @ParameterizedTest(name = "실제 HTTP 신규 가입 - {0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER", "APPLE"])
    fun `제공자 응답을 실제 HTTP로 받아도 신규 가입 로그인 결과는 같고 요청은 GET 한 번이다`(provider: SocialProvider) {
        val email = "${provider.name.lowercase()}-live@example.com"
        upstream.reply(OauthProviderFixtures.upstreamPath(provider), json(provider, email))

        val response = login(provider, OauthProviderFixtures.loginToken(provider, SOCIAL_ID, email))

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<String>("data.member.email")).isEqualTo(email)
        assertThat(response.path<Boolean>("data.isExistingUser")).isFalse()
        assertThat(memberJpaRepository.findByProviderAndSocialId(provider, SOCIAL_ID)?.email).isEqualTo(email)
        assertThat(upstream.received).containsExactly(expectedRequest(provider))
    }

    @ParameterizedTest(name = "302 응답 - {0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER"])
    fun `제공자의 302 응답은 따라가지 않고 400 AU101이며 회원을 만들지 않는다`(provider: SocialProvider) {
        redirectUpstream(provider)

        val response = login(provider, OauthProviderFixtures.ACCESS_TOKEN)

        MobileLoginSnippetGolden.assertResponseMatches(MobileLoginSnippetGolden.OAUTH_USER_INFO_FAILED, response)
        assertThat(upstream.received.map { it.path }).containsExactly(OauthProviderFixtures.upstreamPath(provider))
        assertThat(memberIds()).isEmpty()
    }

    @Test
    fun `Apple 공개키 조회의 302 응답은 따라가지 않고 503 AU402이며 회원을 만들지 않는다`() {
        redirectUpstream(SocialProvider.APPLE)

        val token = OauthProviderFixtures.loginToken(SocialProvider.APPLE, SOCIAL_ID, "apple@example.com")
        val response = login(SocialProvider.APPLE, token)

        MobileLoginSnippetGolden.assertResponseMatches(MobileLoginSnippetGolden.OAUTH_SERVER_ERROR, response)
        assertThat(upstream.received.map { it.path }).containsExactly(OauthProviderFixtures.APPLE_KEYS_PATH)
        assertThat(memberIds()).isEmpty()
    }

    private fun redirectUpstream(provider: SocialProvider) {
        upstream.reply(REDIRECTED_PATH, json(provider, "redirected@example.com"))
        upstream.reply(
            OauthProviderFixtures.upstreamPath(provider),
            LocalHttpServer.Reply(FOUND, headers = mapOf(HttpHeaders.LOCATION to upstream.url(REDIRECTED_PATH)))
        )
    }

    private fun json(provider: SocialProvider, email: String): LocalHttpServer.Reply = LocalHttpServer.Reply(
        status = OK,
        body = OauthProviderFixtures.upstreamBody(provider, SOCIAL_ID, email),
        headers = mapOf(HttpHeaders.CONTENT_TYPE to MediaType.APPLICATION_JSON_VALUE)
    )

    private fun expectedRequest(provider: SocialProvider): LocalHttpServer.Received {
        val bearer = "Bearer ${OauthProviderFixtures.ACCESS_TOKEN}"
        val authorization = bearer.takeUnless { provider == SocialProvider.APPLE }
        return LocalHttpServer.Received("GET", OauthProviderFixtures.upstreamPath(provider), authorization)
    }

    private companion object {
        const val SOCIAL_ID = "70001"
        const val REDIRECTED_PATH = "/redirected"
        const val OK = 200
        const val FOUND = 302
    }
}
