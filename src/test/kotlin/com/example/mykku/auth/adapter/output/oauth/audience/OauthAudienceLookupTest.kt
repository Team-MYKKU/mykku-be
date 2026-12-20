package com.example.mykku.auth.adapter.output.oauth.audience

import com.example.mykku.auth.config.OauthAudienceProperties
import com.example.mykku.auth.support.AudienceFixtures
import com.example.mykku.auth.support.OauthProviderFixtures.ACCESS_TOKEN
import com.example.mykku.auth.support.expectGoogleTokenInfo
import com.example.mykku.auth.support.expectKakaoTokenInfo
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.config.Jackson2CompatibleDefaults
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.MediaType
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.io.IOException
import java.net.http.HttpClient
import java.time.Duration

@DisplayName("OAuth 발급 대상 확인 호출 - 토큰은 URL에 두지 않고, 응답을 발급 대상·토큰 무효·확인 불가로 나눈다 (SEC-02)")
class OauthAudienceLookupTest {

    private val lookup = OauthAudienceLookup(OauthAudienceProperties(), Jackson2CompatibleDefaults.jsonMapper())
    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()

    init {
        ReflectionTestUtils.setField(lookup, "restClient", builder.build())
    }

    @AfterEach
    fun verifyRequests() {
        server.verify()
    }

    @Test
    fun `Google은 tokeninfo에 토큰을 POST 폼 본문으로만 보내고 aud·azp를 읽는다`() {
        server.expectGoogleTokenInfo(AudienceFixtures.googleTokenInfo("aud-client", "azp-client"))

        val result = lookup.lookup(SocialProvider.GOOGLE, ACCESS_TOKEN)

        assertThat(result).isEqualTo(AudienceLookup.Issued(mapOf("aud" to "aud-client", "azp" to "azp-client")))
    }

    @Test
    fun `Kakao는 access_token_info에 토큰을 Authorization 헤더로만 보내고 숫자 app_id를 문자열로 읽는다`() {
        server.expectKakaoTokenInfo(AudienceFixtures.kakaoTokenInfo("100200"))

        val result = lookup.lookup(SocialProvider.KAKAO, ACCESS_TOKEN)

        assertThat(result).isEqualTo(AudienceLookup.Issued(mapOf("app_id" to "100200")))
    }

    @Test
    fun `200 응답의 발급 대상 필드 중 일부가 없거나 문자열·숫자가 아니면 그 값만 null이다`() {
        val nonScalarAud = """{"aud":{"nested":"x"},"azp":"azp-client"}"""
        val noAzp = """{"aud":"aud-client","sub":"1069"}"""
        server.expectGoogleTokenInfo(withSuccess(nonScalarAud, MediaType.APPLICATION_JSON))
        server.expectGoogleTokenInfo(withSuccess(noAzp, MediaType.APPLICATION_JSON))

        val results = List(2) { lookup.lookup(SocialProvider.GOOGLE, ACCESS_TOKEN) }

        assertThat(results).containsExactly(
            AudienceLookup.Issued(mapOf("aud" to null, "azp" to "azp-client")),
            AudienceLookup.Issued(mapOf("aud" to "aud-client", "azp" to null))
        )
    }

    @Test
    fun `200 응답에 발급 대상 필드가 하나도 없으면(문자열·숫자가 아닌 값 포함) 확인 불가다`() {
        server.expectGoogleTokenInfo(withSuccess("""{"aud":{"nested":"x"},"sub":"1069"}""", MediaType.APPLICATION_JSON))
        server.expectKakaoTokenInfo(AudienceFixtures.kakaoTokenInfo(null))

        val google = lookup.lookup(SocialProvider.GOOGLE, ACCESS_TOKEN)
        val kakao = lookup.lookup(SocialProvider.KAKAO, ACCESS_TOKEN)

        val missing = AudienceLookup.Unavailable("CLAIM_MISSING")
        assertThat(listOf(google, kakao)).containsExactly(missing, missing)
    }

    @ParameterizedTest(name = "Google {0} -> 토큰 무효")
    @ValueSource(ints = [400, 401])
    fun `Google tokeninfo 400·401은 토큰 무효다`(status: Int) {
        server.expectGoogleTokenInfo(withRawStatus(status))

        assertThat(lookup.lookup(SocialProvider.GOOGLE, ACCESS_TOKEN)).isEqualTo(AudienceLookup.TokenRejected(status))
    }

    @ParameterizedTest(name = "Google {0} -> 확인 불가")
    @ValueSource(ints = [403, 404, 429, 500, 502, 503])
    fun `Google tokeninfo의 그 밖의 오류 상태는 확인 불가다`(status: Int) {
        server.expectGoogleTokenInfo(withRawStatus(status))

        val result = lookup.lookup(SocialProvider.GOOGLE, ACCESS_TOKEN)

        assertThat(result).isEqualTo(AudienceLookup.Unavailable("HTTP_$status"))
    }

    @Test
    fun `Kakao access_token_info 401만 토큰 무효이고 400은 확인 불가다`() {
        server.expectKakaoTokenInfo(withRawStatus(401))
        server.expectKakaoTokenInfo(withRawStatus(400))

        val rejected = lookup.lookup(SocialProvider.KAKAO, ACCESS_TOKEN)
        val unavailable = lookup.lookup(SocialProvider.KAKAO, ACCESS_TOKEN)

        assertThat(listOf(rejected, unavailable))
            .containsExactly(AudienceLookup.TokenRejected(401), AudienceLookup.Unavailable("HTTP_400"))
    }

    @Test
    fun `입출력 실패·빈 본문·JSON이 아닌 본문·객체가 아닌 JSON은 확인 불가다`() {
        server.expectGoogleTokenInfo(withException(IOException("connection reset")))
        server.expectGoogleTokenInfo(withSuccess())
        server.expectGoogleTokenInfo(withSuccess("not-json", MediaType.APPLICATION_JSON))
        server.expectGoogleTokenInfo(withSuccess("[]", MediaType.APPLICATION_JSON))

        val results = List(4) { lookup.lookup(SocialProvider.GOOGLE, ACCESS_TOKEN) }

        assertThat(results).containsExactly(
            AudienceLookup.Unavailable("ResourceAccessException"),
            AudienceLookup.Unavailable("EMPTY_BODY"),
            AudienceLookup.Unavailable("StreamReadException"),
            AudienceLookup.Unavailable("NOT_JSON_OBJECT")
        )
    }

    @Test
    fun `발급 대상 객체 뒤에 다른 JSON 값이 이어진 본문도 운영 매퍼처럼 첫 객체로 읽는다`() {
        server.expectGoogleTokenInfo(
            withSuccess("""{"aud":"aud-client","azp":"azp-client"} {"aud":"other"}""", MediaType.APPLICATION_JSON)
        )

        val result = lookup.lookup(SocialProvider.GOOGLE, ACCESS_TOKEN)

        assertThat(result).isEqualTo(AudienceLookup.Issued(mapOf("aud" to "aud-client", "azp" to "azp-client")))
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = SocialProvider::class, names = ["NAVER", "APPLE", "EMAIL"])
    fun `원격 확인을 하지 않는 제공자는 호출 없이 확인 불가다`(provider: SocialProvider) {
        assertThat(lookup.lookup(provider, ACCESS_TOKEN)).isEqualTo(AudienceLookup.Unavailable("UNSUPPORTED_PROVIDER"))
    }

    @Test
    fun `확인 호출용 RestClient는 설정한 연결·읽기 타임아웃과 리다이렉트 안 따라감을 쓴다`() {
        val properties = OauthAudienceProperties().apply {
            checkConnectTimeout = Duration.ofMillis(700)
            checkReadTimeout = Duration.ofMillis(1200)
        }
        val factory = requestFactoryOf(OauthAudienceLookup(properties, Jackson2CompatibleDefaults.jsonMapper()))
        val httpClient = ReflectionTestUtils.getField(factory, "httpClient") as HttpClient

        assertThat(ReflectionTestUtils.getField(factory, "readTimeout")).isEqualTo(Duration.ofMillis(1200))
        assertThat(httpClient.connectTimeout()).contains(Duration.ofMillis(700))
        assertThat(httpClient.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER)
    }

    @Test
    fun `기본 설정의 확인 호출용 RestClient는 연결 3초·읽기 5초다`() {
        val factory =
            requestFactoryOf(OauthAudienceLookup(OauthAudienceProperties(), Jackson2CompatibleDefaults.jsonMapper()))
        val httpClient = ReflectionTestUtils.getField(factory, "httpClient") as HttpClient

        assertThat(ReflectionTestUtils.getField(factory, "readTimeout")).isEqualTo(Duration.ofSeconds(5))
        assertThat(httpClient.connectTimeout()).contains(Duration.ofSeconds(3))
    }

    private fun requestFactoryOf(target: OauthAudienceLookup): JdkClientHttpRequestFactory {
        val client = ReflectionTestUtils.getField(target, "restClient") as RestClient
        return ReflectionTestUtils.getField(client, "clientRequestFactory") as JdkClientHttpRequestFactory
    }
}
