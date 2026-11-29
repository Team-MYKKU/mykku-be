package com.example.mykku.auth.adapter.output.oauth.client

import com.example.mykku.auth.config.OauthHttpClientProperties
import com.example.mykku.auth.config.RestClientConfig
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.member.domain.vo.SocialProvider
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.web.client.ExpectedCount
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.io.IOException

@DisplayName("Google·Kakao·Naver OAuth 클라이언트 요청과 오류 매핑 단위 테스트")
class OauthClientErrorMappingTest {

    private val builder = RestClientConfig().restClient(OauthHttpClientProperties()).mutate()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val restClient = builder.build()

    @AfterEach
    fun verifyProviderRequests() {
        server.verify()
    }

    @Test
    fun `Google 클라이언트는 userinfo v2를 GET과 Bearer 토큰으로 조회해 응답 값을 돌려준다`() {
        expectUserInfo(SocialProvider.GOOGLE, json(googleBody()))

        val result = GoogleOauthClient(restClient).verifyAndGetUserInfo(TOKEN)

        assertThat(listOf(result.id, result.email, result.picture))
            .containsExactly("google-1", "google@example.com", GOOGLE_PICTURE)
    }

    @Test
    fun `Kakao 클라이언트는 v2 user me를 GET과 Bearer 토큰으로 조회해 응답 값을 돌려준다`() {
        expectUserInfo(SocialProvider.KAKAO, json(kakaoBody()))

        val result = KakaoOauthClient(restClient).verifyAndGetUserInfo(TOKEN)

        assertThat(result.id).isEqualTo(4001L)
        assertThat(result.properties?.profileImage).isEqualTo(KAKAO_PROPERTIES_IMAGE)
        assertThat(result.kakaoAccount?.profile?.profileImageUrl).isEqualTo(KAKAO_ACCOUNT_IMAGE)
        assertThat(result.kakaoAccount?.email).isEqualTo("kakao@example.com")
    }

    @Test
    fun `Naver 클라이언트는 v1 nid me를 GET과 Bearer 토큰으로 조회해 resultcode 00 응답을 돌려준다`() {
        expectUserInfo(SocialProvider.NAVER, json(naverBody(resultCode = "00")))

        val result = NaverOauthClient(restClient).verifyAndGetUserInfo(TOKEN)

        assertThat(result.resultCode).isEqualTo("00")
        assertThat(listOf(result.response.id, result.response.email, result.response.profileImage))
            .containsExactly("naver-1", "naver@example.com", NAVER_IMAGE)
    }

    @ParameterizedTest(name = "{0} 응답 {1} -> {2}")
    @MethodSource("statusMappings")
    fun `제공자 HTTP 오류 상태는 401 AU203, 403 AU204, 그 밖의 4xx AU101, 5xx AU402가 된다`(
        provider: SocialProvider,
        status: Int,
        expected: AuthErrorCode
    ) {
        expectUserInfo(provider, withRawStatus(status))

        assertRejected(provider, expected)
    }

    @ParameterizedTest(name = "현재 동작 - {0} 연결 실패 -> OAUTH_USER_INFO_FAILED")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER"])
    fun `현재 동작 - 제공자 연결 실패는 503 AU401이 아니라 400 AU101이 된다`(provider: SocialProvider) {
        expectUserInfo(provider, withException(IOException("connection refused")))

        assertRejected(provider, AuthErrorCode.OAUTH_USER_INFO_FAILED)
    }

    @ParameterizedTest(name = "{0} JSON이 아닌 본문 -> OAUTH_USER_INFO_FAILED")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER"])
    fun `제공자 응답이 JSON으로 읽히지 않으면 400 AU101이 된다`(provider: SocialProvider) {
        expectUserInfo(provider, withSuccess("not-json", MediaType.APPLICATION_JSON))

        assertRejected(provider, AuthErrorCode.OAUTH_USER_INFO_FAILED)
    }

    @ParameterizedTest(name = "{0} 빈 본문 -> OAUTH_USER_INFO_FAILED")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER"])
    fun `제공자 응답 본문이 비어 있으면 400 AU101이 된다`(provider: SocialProvider) {
        expectUserInfo(provider, withSuccess())

        assertRejected(provider, AuthErrorCode.OAUTH_USER_INFO_FAILED)
    }

    @Test
    fun `Naver resultcode가 00이 아니면 사용자 정보가 있어도 400 AU101이 된다`() {
        expectUserInfo(SocialProvider.NAVER, json(naverBody(resultCode = "024")))

        assertRejected(SocialProvider.NAVER, AuthErrorCode.OAUTH_USER_INFO_FAILED)
    }

    @ParameterizedTest
    @ValueSource(strings = ["""{"properties":{"nickname":"카카오"}}""", """{"id":null,"properties":{"nickname":"카카오"}}"""])
    fun `현재 동작 - Kakao 응답에 id가 없거나 null이면 오류 없이 id 0으로 읽는다`(body: String) {
        expectUserInfo(SocialProvider.KAKAO, withSuccess(body, MediaType.APPLICATION_JSON))

        val result = KakaoOauthClient(restClient).verifyAndGetUserInfo(TOKEN)

        assertThat(result.id).isEqualTo(0L)
    }

    @Test
    fun `현재 동작 - Google 응답에 쓰지 않는 name이 없어도 역직렬화에 실패해 400 AU101이 된다`() {
        expectUserInfo(SocialProvider.GOOGLE, json(googleBody() - "name"))

        assertRejected(SocialProvider.GOOGLE, AuthErrorCode.OAUTH_USER_INFO_FAILED)
    }

    @Test
    fun `요청 블록이 던진 AuthException은 코드를 바꾸지 않고 그대로 전달한다`() {
        val probe = ProbeOauthClient()

        val exception = assertThrows<AuthException> { probe.call { throw AuthException.unauthorized() } }

        assertThat(exception.errorCode).isEqualTo(AuthErrorCode.UNAUTHORIZED)
    }

    private fun assertRejected(provider: SocialProvider, expected: AuthErrorCode) {
        val exception = assertThrows<AuthException> { callUserInfo(provider) }
        assertThat(exception.errorCode).isEqualTo(expected)
    }

    private fun callUserInfo(provider: SocialProvider): Any = when (provider) {
        SocialProvider.GOOGLE -> GoogleOauthClient(restClient).verifyAndGetUserInfo(TOKEN)
        SocialProvider.KAKAO -> KakaoOauthClient(restClient).verifyAndGetUserInfo(TOKEN)
        SocialProvider.NAVER -> NaverOauthClient(restClient).verifyAndGetUserInfo(TOKEN)
        else -> throw IllegalArgumentException(provider.name)
    }

    private fun expectUserInfo(provider: SocialProvider, response: ResponseCreator) {
        server.expect(ExpectedCount.once(), requestTo(USER_INFO_URLS.getValue(provider)))
            .andExpect(method(HttpMethod.GET))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer $TOKEN"))
            .andRespond(response)
    }

    private fun json(body: Map<String, Any>): ResponseCreator =
        withSuccess(MAPPER.writeValueAsString(body), MediaType.APPLICATION_JSON)

    private fun googleBody(): Map<String, Any> = mapOf(
        "id" to "google-1",
        "email" to "google@example.com",
        "verified_email" to true,
        "name" to "구글 사용자",
        "given_name" to "사용자",
        "family_name" to "구글",
        "picture" to GOOGLE_PICTURE
    )

    private fun kakaoBody(): Map<String, Any> = mapOf(
        "id" to 4001L,
        "connected_at" to "2026-11-28T00:00:00Z",
        "properties" to mapOf("nickname" to "카카오", "profile_image" to KAKAO_PROPERTIES_IMAGE),
        "kakao_account" to mapOf(
            "has_email" to true,
            "email" to "kakao@example.com",
            "profile" to mapOf("nickname" to "카카오", "profile_image_url" to KAKAO_ACCOUNT_IMAGE)
        )
    )

    private fun naverBody(resultCode: String): Map<String, Any> = mapOf(
        "resultcode" to resultCode,
        "message" to "success",
        "response" to mapOf("id" to "naver-1", "email" to "naver@example.com", "profile_image" to NAVER_IMAGE)
    )

    private class ProbeOauthClient : AbstractOauthClient() {
        fun <T> call(block: () -> T): T {
            return executeOauthRequest("PROBE", block = block)
        }
    }

    companion object {
        private const val TOKEN = "provider-access-token"
        private const val GOOGLE_PICTURE = "https://lh3.googleusercontent.com/google-1.png"
        private const val KAKAO_PROPERTIES_IMAGE = "https://k.kakaocdn.net/properties.png"
        private const val KAKAO_ACCOUNT_IMAGE = "https://k.kakaocdn.net/account.png"
        private const val NAVER_IMAGE = "https://phinf.pstatic.net/naver-1.png"
        private val MAPPER = jacksonObjectMapper()
        private val USER_INFO_URLS = mapOf(
            SocialProvider.GOOGLE to "https://www.googleapis.com/oauth2/v2/userinfo",
            SocialProvider.KAKAO to "https://kapi.kakao.com/v2/user/me",
            SocialProvider.NAVER to "https://openapi.naver.com/v1/nid/me"
        )
        private val STATUS_MAPPINGS = listOf(
            400 to AuthErrorCode.OAUTH_USER_INFO_FAILED,
            401 to AuthErrorCode.OAUTH_INVALID_TOKEN,
            403 to AuthErrorCode.OAUTH_ACCESS_DENIED,
            404 to AuthErrorCode.OAUTH_USER_INFO_FAILED,
            429 to AuthErrorCode.OAUTH_USER_INFO_FAILED,
            500 to AuthErrorCode.OAUTH_SERVER_ERROR,
            502 to AuthErrorCode.OAUTH_SERVER_ERROR,
            503 to AuthErrorCode.OAUTH_SERVER_ERROR
        )

        @JvmStatic
        fun statusMappings(): List<Arguments> = USER_INFO_URLS.keys.flatMap { provider ->
            STATUS_MAPPINGS.map { (status, code) -> Arguments.of(provider, status, code) }
        }
    }
}
