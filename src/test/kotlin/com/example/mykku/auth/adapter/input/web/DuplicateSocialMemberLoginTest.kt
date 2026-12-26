package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.domain.vo.SocialProvider
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.MediaType
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess

@DisplayName(
    "같은 provider·socialId 회원 행은 V49 UNIQUE로 둘째 행이 저장되지 않고, 그 계정의 모바일 로그인은 제공자와 관계없이 " +
        "남은 한 행으로 200 기존 회원이며 회원 행은 그대로다 (BUG-01)"
)
class DuplicateSocialMemberLoginTest : OauthLoginTestSupport() {

    @Autowired
    private lateinit var tokenProvider: TokenProvider

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER", "APPLE"])
    fun `같은 provider와 socialId의 둘째 회원 행은 거부되고 로그인은 첫 행으로 200 기존 회원이며 회원 행을 만들거나 바꾸지 않는다`(
        provider: SocialProvider
    ) {
        val first = saveSocialMember("firstdup", "first-dup@example.com", provider)
        assertThrows<DataIntegrityViolationException> { saveSocialMember(null, "second-dup@example.com", provider) }
        val rows = memberRows()
        val email = "${provider.name.lowercase()}-duplicate-login@example.com"
        val upstream = OauthProviderFixtures.upstreamBody(provider, SOCIAL_ID, email)
        bindMockServer().expectUpstream(provider, withSuccess(upstream, MediaType.APPLICATION_JSON))

        val response = login(provider, OauthProviderFixtures.loginToken(provider, SOCIAL_ID, email))

        assertExistingMemberLogin(response, first)
        assertThat(memberRows()).isEqualTo(rows)
    }

    private fun assertExistingMemberLogin(response: Response, member: MemberJpaEntity) {
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<String>("message")).isEqualTo("로그인 성공")
        assertThat(response.path<Boolean>("data.isExistingUser")).isTrue()
        assertThat(response.path<String>("data.member.memberId")).isEqualTo(member.memberId)
        assertThat(tokenProvider.getMemberIdFromToken(response.path("data.accessToken"))).isEqualTo(member.id)
    }

    private fun saveSocialMember(memberId: String?, email: String, provider: SocialProvider): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = email, socialId = SOCIAL_ID, provider = provider)

    private fun memberRows(): List<List<Any?>> = memberJpaRepository.findAll().sortedBy { it.id }.map {
        listOf(it.id, it.provider, it.socialId, it.email, it.memberId, it.nickname, it.profileImage, it.updatedAt)
    }

    companion object {
        private const val SOCIAL_ID = "71071"
    }
}
