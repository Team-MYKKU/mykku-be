package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.DomainErrorCode
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("모바일 로그인 요청 검증 실경로 - DTO init의 C101·AU102 (OAuth 호출 없음)")
class MobileLoginRequestValidationTest : OauthLoginTestSupport() {

    @BeforeEach
    fun forbidOauthRequests() {
        bindMockServer()
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("missingTokens")
    fun `제공자에 필요한 토큰이 없거나 비어 있으면 400 C101이고 OAuth를 부르지 않는다`(case: String, body: Map<String, Any?>) {
        assertRejected(body, CommonErrorCode.INVALID_INPUT)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("emailProvider")
    fun `EMAIL 제공자는 토큰이 있어도 400 AU102이고 OAuth를 부르지 않는다`(case: String, body: Map<String, Any?>) {
        assertRejected(body, AuthErrorCode.MOBILE_LOGIN_NOT_SUPPORTED)
    }

    private fun assertRejected(body: Map<String, Any?>, errorCode: DomainErrorCode) {
        val response = postLogin(body)

        assertThat(response.statusCode).isEqualTo(400)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8))
            .isEqualTo("""{"code":"${errorCode.code}","message":"${errorCode.message}"}""")
        assertThat(memberIds()).isEmpty()
    }

    companion object {
        private val ACCESS_TOKEN_PROVIDERS = listOf("KAKAO", "NAVER")
        private val BLANKS = listOf("" to "빈 문자열", "   " to "공백만")

        @JvmStatic
        fun missingTokens(): List<Arguments> =
            accessTokenAbsent() + blankTokens() + swappedTokens() + appleIdTokenAbsent() + providerAbsent()

        @JvmStatic
        fun emailProvider(): List<Arguments> = listOf(
            case("EMAIL + idToken", "provider" to "EMAIL", "idToken" to "token"),
            case("EMAIL + accessToken·idToken", "provider" to "EMAIL", "accessToken" to "token", "idToken" to "token")
        )

        private fun accessTokenAbsent(): List<Arguments> = ACCESS_TOKEN_PROVIDERS.flatMap { provider ->
            listOf(
                case("$provider accessToken 키 없음", "provider" to provider),
                case("$provider accessToken null", "provider" to provider, "accessToken" to null)
            )
        }

        private fun blankTokens(): List<Arguments> = (listOf("GOOGLE") + ACCESS_TOKEN_PROVIDERS).flatMap { provider ->
            BLANKS.map { (token, label) ->
                case("$provider accessToken $label", "provider" to provider, "accessToken" to token)
            }
        } + BLANKS.map { (token, label) -> case("APPLE idToken $label", "provider" to "APPLE", "idToken" to token) }

        private fun swappedTokens(): List<Arguments> = (listOf("GOOGLE") + ACCESS_TOKEN_PROVIDERS).map { provider ->
            case("$provider idToken만 있음", "provider" to provider, "idToken" to "token")
        } + case("APPLE accessToken만 있음", "provider" to "APPLE", "accessToken" to "token")

        private fun appleIdTokenAbsent(): List<Arguments> = listOf(case("APPLE idToken 키 없음", "provider" to "APPLE"))

        private fun providerAbsent(): List<Arguments> = listOf(
            case("provider 키 없음", "accessToken" to "token"),
            case("provider null", "provider" to null, "accessToken" to "token")
        )

        private fun case(name: String, vararg fields: Pair<String, Any?>): Arguments =
            Arguments.of(name, mapOf(*fields))
    }
}
