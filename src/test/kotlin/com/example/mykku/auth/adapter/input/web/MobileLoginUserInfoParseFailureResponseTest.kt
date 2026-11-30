package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.support.MobileLoginSnippetGolden
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.http.MediaType
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess

@DisplayName("모바일 로그인 - 제공자 사용자 정보를 쓸 수 없는 응답은 400 AU101 스니펫과 바이트가 같다 (BUG-09 고정)")
class MobileLoginUserInfoParseFailureResponseTest : OauthLoginTestSupport() {

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("unusableBodies")
    fun `JSON이 아니거나 비었거나 필수 필드가 없는 사용자 정보 응답은 지금처럼 400 AU101이고 회원을 만들지 않는다`(
        provider: SocialProvider,
        case: String,
        body: ResponseCreator
    ) {
        bindMockServer().expectUpstream(provider, body)

        val response = login(provider, OauthProviderFixtures.ACCESS_TOKEN)

        MobileLoginSnippetGolden.assertResponseMatches(MobileLoginSnippetGolden.OAUTH_USER_INFO_FAILED, response)
        assertThat(memberIds()).isEmpty()
    }

    @Test
    fun `Naver resultcode가 00이 아니면 사용자 정보가 있어도 400 AU101 스니펫과 같다`() {
        val body = """{"resultcode":"024","message":"Authentication failed","response":{"id":"naver-1"}}"""
        bindMockServer().expectUpstream(SocialProvider.NAVER, withSuccess(body, MediaType.APPLICATION_JSON))

        val response = login(SocialProvider.NAVER, OauthProviderFixtures.ACCESS_TOKEN)

        MobileLoginSnippetGolden.assertResponseMatches(MobileLoginSnippetGolden.OAUTH_USER_INFO_FAILED, response)
        assertThat(memberIds()).isEmpty()
    }

    companion object {
        private val PROVIDERS = listOf(SocialProvider.GOOGLE, SocialProvider.KAKAO, SocialProvider.NAVER)
        private val BAD_FIELDS = mapOf(
            SocialProvider.GOOGLE to """{"id":"google-1","email":"g@example.com","verified_email":true}""",
            SocialProvider.KAKAO to """{"id":"kakao-not-a-number","connected_at":"2026-11-29T00:00:00Z"}""",
            SocialProvider.NAVER to """{"resultcode":"00","message":"success"}"""
        )

        @JvmStatic
        fun unusableBodies(): List<Arguments> = PROVIDERS.flatMap { provider ->
            val badFields = withSuccess(BAD_FIELDS.getValue(provider), MediaType.APPLICATION_JSON)
            listOf(
                Arguments.of(provider, "JSON이 아닌 본문", withSuccess("not-json", MediaType.APPLICATION_JSON)),
                Arguments.of(provider, "빈 본문", withSuccess()),
                Arguments.of(provider, "필수 필드 없음·형식 틀림", badFields)
            )
        }
    }
}
