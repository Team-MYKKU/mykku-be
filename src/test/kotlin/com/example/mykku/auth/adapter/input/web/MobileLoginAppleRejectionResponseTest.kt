package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.support.AppleIdTokenFixtures
import com.example.mykku.auth.support.AppleIdTokenFixtures.Claims
import com.example.mykku.auth.support.MobileLoginSnippetGolden
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.http.MediaType
import org.springframework.test.web.client.ExpectedCount
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.io.IOException

@DisplayName("모바일 로그인 - Apple idToken 거부 응답은 지금 매핑대로 스니펫 골든과 바이트가 같다 (BUG-09 고정)")
class MobileLoginAppleRejectionResponseTest : OauthLoginTestSupport() {

    @ParameterizedTest(name = "{0} -> {2}")
    @MethodSource("tokenRejections")
    fun `JWKS를 부르기 전에 거부되는 idToken은 JWKS 호출 없이 지금 응답 그대로다`(case: String, idToken: String, snippet: String) {
        bindMockServer().expectUpstream(SocialProvider.APPLE, JWKS, ExpectedCount.never())

        val response = login(SocialProvider.APPLE, idToken)

        MobileLoginSnippetGolden.assertResponseMatches(snippet, response)
        assertThat(memberIds()).isEmpty()
    }

    @ParameterizedTest(name = "{0} -> {2}")
    @MethodSource("verificationRejections")
    fun `JWKS 공개키로 검증하다 거부되는 idToken은 JWKS 1회 뒤 지금 응답 그대로다`(case: String, claims: Claims, snippet: String) {
        bindMockServer().expectUpstream(SocialProvider.APPLE, JWKS)

        val response = login(SocialProvider.APPLE, AppleIdTokenFixtures.idToken(claims))

        MobileLoginSnippetGolden.assertResponseMatches(snippet, response)
        assertThat(memberIds()).isEmpty()
    }

    @ParameterizedTest(name = "{0} -> OAUTH_SERVER_ERROR")
    @MethodSource("jwksFailures")
    fun `JWKS 조회·해석이 실패하면 503 AU402 스니펫과 같다`(case: String, jwks: ResponseCreator) {
        bindMockServer().expectUpstream(SocialProvider.APPLE, jwks)

        val response = login(SocialProvider.APPLE, AppleIdTokenFixtures.idToken())

        MobileLoginSnippetGolden.assertResponseMatches(MobileLoginSnippetGolden.OAUTH_SERVER_ERROR, response)
        assertThat(memberIds()).isEmpty()
    }

    companion object {
        private val JWKS = AppleIdTokenFixtures.jwks(AppleIdTokenFixtures.KID to AppleIdTokenFixtures.SIGNING_KEY)
        private const val INVALID = MobileLoginSnippetGolden.OAUTH_INVALID_TOKEN
        private const val USER_INFO_FAILED = MobileLoginSnippetGolden.OAUTH_USER_INFO_FAILED
        private const val SERVER_ERROR = MobileLoginSnippetGolden.OAUTH_SERVER_ERROR

        @JvmStatic
        fun tokenRejections(): List<Arguments> {
            val payloadAndSignature = AppleIdTokenFixtures.idToken().substringAfter(".")
            return listOf(
                Arguments.of("점으로 나눈 부분이 둘", "header.payload", INVALID),
                Arguments.of("점으로 나눈 부분이 넷", AppleIdTokenFixtures.idToken() + ".extra", INVALID),
                Arguments.of("헤더에 kid 없음", AppleIdTokenFixtures.idToken(Claims(kid = null)), INVALID),
                Arguments.of("Base64 URL이 아닌 헤더", "!!!.$payloadAndSignature", USER_INFO_FAILED),
                Arguments.of("JSON이 아닌 헤더", "${base64("not-json")}.$payloadAndSignature", USER_INFO_FAILED)
            )
        }

        @JvmStatic
        fun verificationRejections(): List<Arguments> = listOf(
            Arguments.of("발급자가 Apple이 아님", Claims(issuer = "https://evil.example.com"), INVALID),
            Arguments.of("만료", Claims(expiresAt = AppleIdTokenFixtures.minutesFromNow(-1)), USER_INFO_FAILED),
            Arguments.of("다른 키로 서명", Claims(signer = AppleIdTokenFixtures.ROTATED_KEY.private), USER_INFO_FAILED),
            Arguments.of("exp 없음", Claims(expiresAt = null), USER_INFO_FAILED),
            Arguments.of("sub 없음", Claims(subject = null), USER_INFO_FAILED),
            Arguments.of("kid가 JWKS에 없음", Claims(kid = AppleIdTokenFixtures.UNKNOWN_KID), SERVER_ERROR)
        )

        @JvmStatic
        fun jwksFailures(): List<Arguments> = listOf(
            Arguments.of("404", withRawStatus(404)),
            Arguments.of("500", withRawStatus(500)),
            Arguments.of("연결 실패", withException(IOException("connection reset"))),
            Arguments.of("본문 없음", withSuccess()),
            Arguments.of("JSON이 아닌 본문", withSuccess("not-json", MediaType.APPLICATION_JSON)),
            Arguments.of("keys 없는 본문", withSuccess("{}", MediaType.APPLICATION_JSON)),
            Arguments.of("키에 n 없음", AppleIdTokenFixtures.jwksOfEntries(keyWithout("n"))),
            Arguments.of("키에 kid 없음", AppleIdTokenFixtures.jwksOfEntries(keyWithout("kid"))),
            Arguments.of("빈 keys 배열", AppleIdTokenFixtures.jwksOfEntries())
        )

        private fun keyWithout(field: String): Map<String, String> =
            AppleIdTokenFixtures.jwk(AppleIdTokenFixtures.KID, AppleIdTokenFixtures.SIGNING_KEY) - field

        private fun base64(text: String): String = AppleIdTokenFixtures.base64Url(text.toByteArray())
    }
}
