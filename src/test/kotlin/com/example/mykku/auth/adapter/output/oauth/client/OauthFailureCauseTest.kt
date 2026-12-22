package com.example.mykku.auth.adapter.output.oauth.client

import ch.qos.logback.classic.Level
import com.example.mykku.auth.adapter.output.oauth.OauthFailureCause
import com.example.mykku.auth.config.RestClientConfig
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.auth.support.AppleIdTokenFixtures
import com.example.mykku.auth.support.AppleIdTokenFixtures.Claims
import com.example.mykku.auth.support.AppleIdTokenFixtures.KID
import com.example.mykku.auth.support.AppleIdTokenFixtures.ROTATED_KEY
import com.example.mykku.auth.support.AppleIdTokenFixtures.SIGNING_KEY
import com.example.mykku.auth.support.OauthProviderFixtures.ACCESS_TOKEN
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.util.LogCapture
import tools.jackson.core.JacksonException
import com.example.mykku.config.Jackson2CompatibleDefaults
import io.jsonwebtoken.ExpiredJwtException
import io.jsonwebtoken.MalformedJwtException
import io.jsonwebtoken.security.SignatureException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.HttpServerErrorException
import org.springframework.web.client.ResourceAccessException
import org.springframework.web.client.RestClientException
import java.io.IOException

@DisplayName("OAuth 실패 원인 구분 - 응답 코드는 그대로 두고 로그 태그·예외 cause로만 나눈다 (BUG-09)")
class OauthFailureCauseTest {

    private val builder = RestClientConfig().restClient().mutate()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val restClient = builder.build()
    private val apple = AppleOauthClient(restClient, MAPPER)

    @AfterEach
    fun verifyRequests() {
        server.verify()
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER"])
    fun `userinfo 입출력 실패는 400 AU101 그대로이고 UPSTREAM_IO 태그와 원래 예외를 남긴다`(provider: SocialProvider) {
        server.expect(requestTo(USER_INFO_URLS.getValue(provider))).andRespond(withException(IOException("reset")))

        val (exception, errors) = rejectedWithLogs(clientType(provider)) { callUserInfo(provider) }

        assertUserInfoFailed(exception, OauthFailureCause.UPSTREAM_IO, ResourceAccessException::class.java)
        assertThat(errors.single()).startsWith("$provider OAuth upstream I/O error: ").endsWith("[cause=UPSTREAM_IO]")
        assertThat(exception.message).doesNotContain(ACCESS_TOKEN)
    }

    @Test
    fun `userinfo 본문을 읽을 수 없는 그 밖의 오류는 400 AU101 그대로이고 기존 문구에 UNEXPECTED 태그를 더한다`() {
        server.expect(requestTo(USER_INFO_URLS.getValue(SocialProvider.GOOGLE)))
            .andRespond(withSuccess("not-json", MediaType.APPLICATION_JSON))

        val (exception, errors) = rejectedWithLogs(GoogleOauthClient::class.java) {
            callUserInfo(SocialProvider.GOOGLE)
        }

        assertUserInfoFailed(exception, OauthFailureCause.UNEXPECTED, RestClientException::class.java)
        assertThat(errors.single()).startsWith("Unexpected error during GOOGLE OAuth: ").endsWith("[cause=UNEXPECTED]")
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("jwtRejections")
    fun `Apple idToken의 JWT 검증·헤더 디코딩 실패는 400 AU101 그대로이고 TOKEN_INVALID 태그와 원래 예외를 남긴다`(
        case: String,
        idToken: String,
        jwks: ResponseCreator?,
        causeType: Class<out Throwable>
    ) {
        jwks?.let { server.expect(requestTo(APPLE_KEYS_URL)).andRespond(it) }

        val (exception, errors) = rejectedWithLogs(AppleOauthClient::class.java) { apple.verifyAndGetUserInfo(idToken) }

        assertUserInfoFailed(exception, OauthFailureCause.TOKEN_INVALID, causeType)
        assertThat(errors.single()).startsWith("APPLE OAuth token rejected by JWT validation: ")
        assertThat(errors.single()).endsWith("[cause=TOKEN_INVALID]")
    }

    @Test
    fun `exp 없는 Apple idToken은 NPE에 기대지 않고 TOKEN_NO_EXP 부가 메시지로 400 AU101을 그대로 낸다`() {
        server.expect(requestTo(APPLE_KEYS_URL)).andRespond(JWKS)
        val token = AppleIdTokenFixtures.idToken(Claims(expiresAt = null))

        val exception = assertThrows<AuthException> { apple.verifyAndGetUserInfo(token) }

        assertThat(exception.errorCode).isEqualTo(AuthErrorCode.OAUTH_USER_INFO_FAILED)
        assertThat(exception.message).contains(OauthFailureCause.TOKEN_NO_EXP.tag)
        assertThat(exception.cause).isNull()
    }

    @Test
    fun `헤더 kid가 JWKS에 없으면 503 AU402 그대로이고 KID_NOT_FOUND 태그로 조회 실패와 구분한다`() {
        server.expect(requestTo(APPLE_KEYS_URL)).andRespond(JWKS)
        val token = AppleIdTokenFixtures.idToken(Claims(kid = AppleIdTokenFixtures.UNKNOWN_KID))

        val (exception, errors) = rejectedWithLogs(AppleOauthClient::class.java) { apple.verifyAndGetUserInfo(token) }

        assertThat(exception.errorCode).isEqualTo(AuthErrorCode.OAUTH_SERVER_ERROR)
        assertThat(exception.message).contains(OauthFailureCause.KID_NOT_FOUND.tag)
        assertThat(exception.message).doesNotContain(AppleIdTokenFixtures.UNKNOWN_KID)
        assertThat(exception.cause).isNull()
        assertThat(errors.single()).contains("[cause=KID_NOT_FOUND]")
    }

    @Test
    fun `재조회 간격 안의 모르는 kid는 503 AU402 그대로이고 KID_REFETCH_THROTTLED 태그로 kid 불일치와 구분한다`() {
        server.expect(requestTo(APPLE_KEYS_URL)).andRespond(JWKS)
        val token = AppleIdTokenFixtures.idToken(Claims(kid = AppleIdTokenFixtures.UNKNOWN_KID))
        rejectedWithLogs(AppleOauthClient::class.java) { apple.verifyAndGetUserInfo(token) }

        val (exception, errors) = rejectedWithLogs(AppleOauthClient::class.java) { apple.verifyAndGetUserInfo(token) }

        assertThat(exception.errorCode).isEqualTo(AuthErrorCode.OAUTH_SERVER_ERROR)
        assertThat(exception.message).contains(OauthFailureCause.KID_REFETCH_THROTTLED.tag)
        assertThat(exception.message).doesNotContain(AppleIdTokenFixtures.UNKNOWN_KID)
        assertThat(exception.cause).isNull()
        assertThat(errors.single()).contains("[cause=KID_REFETCH_THROTTLED]")
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("jwksFailures")
    fun `JWKS 조회 실패와 해석 실패는 503 AU402 그대로이고 원인 태그와 원래 예외로 나뉜다`(
        case: String,
        response: ResponseCreator,
        cause: OauthFailureCause,
        causeType: Class<out Throwable>?
    ) {
        server.expect(requestTo(APPLE_KEYS_URL)).andRespond(response)

        val (exception, errors) = rejectedWithLogs(AppleOauthClient::class.java) {
            apple.verifyAndGetUserInfo(AppleIdTokenFixtures.idToken())
        }

        assertThat(exception.errorCode).isEqualTo(AuthErrorCode.OAUTH_SERVER_ERROR)
        assertThat(exception.message).contains(cause.tag)
        causeType?.let { assertThat(exception.cause).isInstanceOf(it) } ?: assertThat(exception.cause).isNull()
        assertThat(errors.single()).contains("[${cause.tag}]")
    }

    private fun rejectedWithLogs(loggerType: Class<*>, call: () -> Any): Pair<AuthException, List<String>> =
        LogCapture(loggerType).use { capture ->
            assertThrows<AuthException> { call() } to capture.messages(Level.ERROR)
        }

    private fun assertUserInfoFailed(
        exception: AuthException,
        cause: OauthFailureCause,
        causeType: Class<out Throwable>
    ) {
        assertThat(exception.errorCode).isEqualTo(AuthErrorCode.OAUTH_USER_INFO_FAILED)
        assertThat(exception.cause).isInstanceOf(causeType)
        assertThat(exception.message).contains(cause.tag, exception.cause!!.javaClass.simpleName)
    }

    private fun callUserInfo(provider: SocialProvider): Any = when (provider) {
        SocialProvider.GOOGLE -> GoogleOauthClient(restClient).verifyAndGetUserInfo(ACCESS_TOKEN)
        SocialProvider.KAKAO -> KakaoOauthClient(restClient).verifyAndGetUserInfo(ACCESS_TOKEN)
        else -> NaverOauthClient(restClient).verifyAndGetUserInfo(ACCESS_TOKEN)
    }

    private fun clientType(provider: SocialProvider): Class<*> = when (provider) {
        SocialProvider.GOOGLE -> GoogleOauthClient::class.java
        SocialProvider.KAKAO -> KakaoOauthClient::class.java
        else -> NaverOauthClient::class.java
    }

    companion object {
        private const val APPLE_KEYS_URL = "https://appleid.apple.com/auth/keys"
        private val MAPPER = Jackson2CompatibleDefaults.jsonMapper()
        private val JWKS = AppleIdTokenFixtures.jwks(KID to SIGNING_KEY)
        private val FETCH = OauthFailureCause.JWKS_FETCH_FAILED
        private val PARSE = OauthFailureCause.JWKS_PARSE_FAILED
        private val USER_INFO_URLS = mapOf(
            SocialProvider.GOOGLE to "https://www.googleapis.com/oauth2/v2/userinfo",
            SocialProvider.KAKAO to "https://kapi.kakao.com/v2/user/me",
            SocialProvider.NAVER to "https://openapi.naver.com/v1/nid/me"
        )

        @JvmStatic
        fun jwtRejections(): List<Arguments> {
            val rest = AppleIdTokenFixtures.idToken().substringAfter(".")
            val notJson = AppleIdTokenFixtures.base64Url("not-json".toByteArray())
            val expired = Claims(expiresAt = AppleIdTokenFixtures.minutesFromNow(-1))
            return listOf(
                Arguments.of("만료", AppleIdTokenFixtures.idToken(expired), JWKS, ExpiredJwtException::class.java),
                Arguments.of(
                    "다른 키로 서명", AppleIdTokenFixtures.idToken(Claims(signer = ROTATED_KEY.private)),
                    JWKS, SignatureException::class.java
                ),
                Arguments.of("Base64 URL이 아닌 헤더", "!!!.$rest", null, MalformedJwtException::class.java),
                Arguments.of("JSON이 아닌 헤더", "$notJson.$rest", null, MalformedJwtException::class.java)
            )
        }

        private fun json(body: String): ResponseCreator = withSuccess(body, MediaType.APPLICATION_JSON)

        @JvmStatic
        fun jwksFailures(): List<Arguments> = listOf(
            Arguments.of("500", withRawStatus(500), FETCH, HttpServerErrorException::class.java),
            Arguments.of("404", withRawStatus(404), FETCH, HttpClientErrorException::class.java),
            Arguments.of("입출력 실패", withException(IOException("reset")), FETCH, ResourceAccessException::class.java),
            Arguments.of("빈 본문", withSuccess(), FETCH, null),
            Arguments.of("JSON이 아닌 본문", json("not-json"), PARSE, JacksonException::class.java),
            Arguments.of("keys 없는 본문", json("{}"), PARSE, NullPointerException::class.java),
            Arguments.of(
                "키에 n 없음",
                AppleIdTokenFixtures.jwksOfEntries(AppleIdTokenFixtures.jwk(KID, SIGNING_KEY) - "n"),
                PARSE, NullPointerException::class.java
            )
        )
    }
}
