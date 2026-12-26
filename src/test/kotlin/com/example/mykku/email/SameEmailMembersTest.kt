package com.example.mykku.email

import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("같은 이메일 회원 중 이메일 로그인·재설정·임시 비밀번호 대상을 고르는 규칙 단위 테스트 (BUG-02)")
class SameEmailMembersTest {

    @Test
    fun `한 명이면 지금 단건 규칙과 같다 - 로그인은 비밀번호가 맞고 대체 주소가 아닐 때, 재설정은 대체 주소가 아닐 때만 대상이다`() {
        val google = member(1, SocialProvider.GOOGLE)
        val placeholder = member(2, SocialProvider.KAKAO, email = "kakao_k-2@kakao.com", socialId = "k-2")

        assertThat(SameEmailMembers(listOf(google)).loginTarget { true }).isSameAs(google)
        assertThat(SameEmailMembers(listOf(google)).loginTarget { false }).isNull()
        assertThat(SameEmailMembers(listOf(placeholder)).loginTarget { true }).isNull()
        assertThat(SameEmailMembers(listOf(placeholder)).passwordResetTarget()).isNull()
        assertThat(SameEmailMembers(listOf(placeholder)).temporaryPasswordTarget()).isSameAs(placeholder)
        assertThat(SameEmailMembers(emptyList()).temporaryPasswordTarget()).isNull()
    }

    @Test
    fun `여럿이면 EMAIL 회원을 먼저, 그다음 가장 작은 id 회원을 고른다`() {
        val google = member(1, SocialProvider.GOOGLE)
        val emailMember = member(5, SocialProvider.EMAIL, socialId = null)
        val kakao = member(3, SocialProvider.KAKAO)
        val members = SameEmailMembers(listOf(google, kakao, emailMember))

        assertThat(members.loginTarget { true }).isSameAs(emailMember)
        assertThat(members.passwordResetTarget()).isSameAs(emailMember)
        assertThat(members.temporaryPasswordTarget()).isSameAs(emailMember)
        assertThat(SameEmailMembers(listOf(google, kakao)).temporaryPasswordTarget()).isSameAs(google)
    }

    @Test
    fun `로그인은 비밀번호가 맞는 회원 중에서 고르고 맞는 첫 회원에서 비밀번호 비교를 멈춘다`() {
        val google = member(1, SocialProvider.GOOGLE)
        val emailMember = member(2, SocialProvider.EMAIL, socialId = null)
        val kakao = member(3, SocialProvider.KAKAO)
        val checked = mutableListOf<Long>()

        val target = SameEmailMembers(listOf(google, emailMember, kakao))
            .loginTarget { checked.add(it.id.value); it.id.value != 2L }

        assertThat(target).isSameAs(google)
        assertThat(checked).containsExactly(2L, 1L)
    }

    @Test
    fun `대체 주소 회원은 id가 작아도 로그인·재설정에서 빠지고 임시 비밀번호도 대체 주소가 아닌 회원이 먼저다`() {
        val placeholder = member(1, SocialProvider.KAKAO, email = "kakao_k-1@kakao.com", socialId = "k-1")
        val google = member(2, SocialProvider.GOOGLE, email = "kakao_k-1@kakao.com")
        val checked = mutableListOf<Long>()
        val members = SameEmailMembers(listOf(placeholder, google))

        assertThat(members.loginTarget { checked.add(it.id.value); true }).isSameAs(google)
        assertThat(checked).containsExactly(2L)
        assertThat(members.passwordResetTarget()).isSameAs(google)
        assertThat(members.temporaryPasswordTarget()).isSameAs(google)
    }

    private fun member(
        id: Long,
        provider: SocialProvider,
        email: String = "same@example.com",
        socialId: String? = "social-$id"
    ): Member = Member.reconstitute(
        id = id,
        memberId = null,
        nickname = null,
        roleId = null,
        profileImage = "",
        provider = provider,
        socialId = socialId,
        email = email,
        password = null,
        emailVerified = false,
        createdAt = LocalDateTime.of(2026, 12, 26, 9, 0)
    )
}
