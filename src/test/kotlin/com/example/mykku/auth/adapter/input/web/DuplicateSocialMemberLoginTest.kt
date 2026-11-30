package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.domain.vo.SocialProvider
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.http.MediaType
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("현재 동작 - 같은 provider·socialId 회원 행이 둘이면 모바일 로그인은 제공자와 관계없이 500 C402 바이트이고 회원 행은 그대로다 (BUG-01)")
class DuplicateSocialMemberLoginTest : OauthLoginTestSupport() {

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER", "APPLE"])
    fun `같은 provider와 socialId의 회원 행이 둘이면 로그인은 500 C402 바이트이고 회원 행을 만들거나 바꾸지 않는다`(
        provider: SocialProvider
    ) {
        val rows = saveDuplicateRows(provider)
        val email = "${provider.name.lowercase()}-duplicate-login@example.com"
        val upstream = OauthProviderFixtures.upstreamBody(provider, SOCIAL_ID, email)
        bindMockServer().expectUpstream(provider, withSuccess(upstream, MediaType.APPLICATION_JSON))

        val response = login(provider, OauthProviderFixtures.loginToken(provider, SOCIAL_ID, email))

        assertServerErrorBytes(response)
        assertThat(memberRows()).isEqualTo(rows)
    }

    private fun saveDuplicateRows(provider: SocialProvider): List<List<Any?>> {
        createAndSaveMember(memberId = "bystander", email = "bystander@example.com", socialId = "bystander-71")
        saveSocialMember("firstdup", "first-dup@example.com", provider)
        saveSocialMember(null, "second-dup@example.com", provider)
        return memberRows()
    }

    private fun saveSocialMember(memberId: String?, email: String, provider: SocialProvider) =
        createAndSaveMember(memberId = memberId, email = email, socialId = SOCIAL_ID, provider = provider)

    private fun memberRows(): List<List<Any?>> = memberJpaRepository.findAll().sortedBy { it.id }.map {
        listOf(it.id, it.provider, it.socialId, it.email, it.memberId, it.nickname, it.profileImage, it.updatedAt)
    }

    private fun assertServerErrorBytes(response: Response) {
        val error = CommonErrorCode.INTERNAL_SERVER_ERROR
        assertThat(response.statusCode).isEqualTo(error.status.value())
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8))
            .isEqualTo("""{"code":"${error.code}","message":"${error.message}"}""")
    }

    companion object {
        private const val SOCIAL_ID = "71071"
    }
}
