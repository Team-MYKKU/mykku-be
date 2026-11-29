package com.example.mykku.auth.adapter.input.web

import com.example.mykku.achievement.adapter.output.persistence.repository.MemberActivityCountJpaRepository
import com.example.mykku.achievement.domain.TitleThreshold
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess

@DisplayName("모바일 로그인 - 신규 소셜 가입 뒤 '첫 만남' 칭호 지급 (AFTER_COMMIT)")
class MobileLoginFirstMeetingTest : OauthLoginTestSupport() {

    @Autowired
    private lateinit var memberActivityCountJpaRepository: MemberActivityCountJpaRepository

    @Autowired
    private lateinit var memberRoleJpaRepository: MemberRoleJpaRepository

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER", "APPLE"])
    fun `신규 소셜 가입은 커밋 뒤 첫 만남 칭호를 대표 칭호로 받고 FIRST_LOGIN 활동 1회를 남긴다`(provider: SocialProvider) {
        val firstMeeting = roleJpaRepository.save(RoleJpaEntity(name = FIRST_MEETING, description = "첫 로그인"))
        val email = "${provider.name.lowercase()}-first@example.com"
        val body = OauthProviderFixtures.upstreamBody(provider, SOCIAL_ID, email)
        bindMockServer().expectUpstream(provider, withSuccess(body, MediaType.APPLICATION_JSON))

        val response = login(provider, OauthProviderFixtures.loginToken(provider, SOCIAL_ID, email))

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<Boolean>("data.isExistingUser")).isFalse()
        val member = memberJpaRepository.findByProviderAndSocialId(provider, SOCIAL_ID)!!
        assertThat(firstLoginCount(member.id)).isEqualTo(1L)
        assertThat(memberRoleJpaRepository.findByMemberIdWithRole(member.id).map { it.role.id })
            .containsExactly(firstMeeting.id)
        assertThat(member.role?.id).isEqualTo(firstMeeting.id)
    }

    private fun firstLoginCount(memberPk: Long): Long? =
        memberActivityCountJpaRepository.findByMemberIdAndActivityType(memberPk, ActivityType.FIRST_LOGIN)?.count

    private companion object {
        const val SOCIAL_ID = "72001"
        val FIRST_MEETING = TitleThreshold.FIRST_MEETING.roleName
    }
}
