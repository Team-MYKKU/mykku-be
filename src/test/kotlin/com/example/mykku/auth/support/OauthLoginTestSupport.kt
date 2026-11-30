package com.example.mykku.auth.support

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.adapter.output.oauth.client.AppleOauthClient
import com.example.mykku.auth.adapter.output.oauth.client.GoogleOauthClient
import com.example.mykku.auth.adapter.output.oauth.client.KakaoOauthClient
import com.example.mykku.auth.adapter.output.oauth.client.NaverOauthClient
import com.example.mykku.member.domain.vo.SocialProvider
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.junit.jupiter.api.AfterEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.client.ClientHttpRequestFactory
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.client.ExpectedCount
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.web.client.RestClient

abstract class OauthLoginTestSupport : BaseControllerTest() {

    @Autowired
    protected lateinit var restClient: RestClient

    @Autowired
    private lateinit var googleOauthClient: GoogleOauthClient

    @Autowired
    private lateinit var kakaoOauthClient: KakaoOauthClient

    @Autowired
    private lateinit var naverOauthClient: NaverOauthClient

    @Autowired
    private lateinit var appleOauthClient: AppleOauthClient

    private var mockServer: MockRestServiceServer? = null

    @AfterEach
    fun restoreOauthRestClient() {
        try {
            mockServer?.verify()
        } finally {
            mockServer = null
            useRestClient(restClient)
        }
    }

    protected fun oauthClients(): List<Any> =
        listOf(googleOauthClient, kakaoOauthClient, naverOauthClient, appleOauthClient)

    protected fun beanRequestFactory(): ClientHttpRequestFactory =
        ReflectionTestUtils.getField(restClient, "clientRequestFactory") as ClientHttpRequestFactory

    protected fun bindMockServer(): MockRestServiceServer {
        val builder = restClient.mutate()
        val server = MockRestServiceServer.bindTo(builder).build()
        useRestClient(builder.build())
        mockServer = server
        return server
    }

    protected fun useRestClient(client: RestClient) {
        oauthClients().forEach { ReflectionTestUtils.setField(it, "restClient", client) }
        (ReflectionTestUtils.getField(appleOauthClient, "cachedAppleKeys") as MutableMap<*, *>).clear()
        ReflectionTestUtils.setField(appleOauthClient, "cacheTimestamp", null)
    }

    protected fun MockRestServiceServer.expectUpstream(
        provider: SocialProvider,
        response: ResponseCreator,
        count: ExpectedCount = ExpectedCount.once()
    ) {
        val expectation = expect(count, requestTo(OauthProviderFixtures.upstreamUrl(provider)))
            .andExpect(method(HttpMethod.GET))
        if (provider != SocialProvider.APPLE) {
            expectation.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer ${OauthProviderFixtures.ACCESS_TOKEN}"))
        }
        expectation.andRespond(response)
    }

    protected fun login(provider: SocialProvider, token: String): Response {
        val tokenField = if (provider == SocialProvider.APPLE) "idToken" else "accessToken"
        return postLogin(mapOf("provider" to provider.name, tokenField to token))
    }

    protected fun postLogin(body: Map<String, Any?>): Response =
        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(body)
            .`when`()
            .post("/api/v1/auth/mobile/login")

    protected fun memberIds(): List<Long> = memberJpaRepository.findAll().map { it.id }
}
