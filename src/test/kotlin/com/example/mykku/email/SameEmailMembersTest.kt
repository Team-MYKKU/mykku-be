package com.example.mykku.email

import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.dao.IncorrectResultSizeDataAccessException
import java.time.LocalDateTime

@DisplayName("같은 이메일 회원 중 이메일 로그인·재설정·임시 비밀번호 대상을 고르는 규칙 단위 테스트 (BUG-02)")
class SameEmailMembersTest {

    @Test
    fun `한 명이면 지금 단건 규칙과 같다 - 로그인은 비밀번호가 맞고 대체 주소가 아닐 때, 재설정은 대체 주소가 아닐 때만 대상이다`() {
        val google = member(1, SocialProvider.GOOGLE)
        val placeholder = member(2, SocialProvider.KAKAO, email = "kakao_k-2@kakao.com", socialId = "k-2")

        assertThat(SameEmailMembers(SAME, listOf(google)).loginTarget { true }).isSameAs(google)
        assertThat(SameEmailMembers(SAME, listOf(google)).loginTarget { false }).isNull()
        assertThat(SameEmailMembers(placeholder.email, listOf(placeholder)).loginTarget { true }).isNull()
        assertThat(SameEmailMembers(placeholder.email, listOf(placeholder)).passwordResetTarget()).isNull()
        assertThat(SameEmailMembers(placeholder.email, listOf(placeholder)).temporaryPasswordTarget())
            .isSameAs(placeholder)
        assertThat(SameEmailMembers(SAME, emptyList()).temporaryPasswordTarget()).isNull()
    }

    @Test
    fun `여럿이면 EMAIL 회원을 먼저, 그다음 가장 작은 id 회원을 고른다`() {
        val google = member(1, SocialProvider.GOOGLE)
        val emailMember = member(5, SocialProvider.EMAIL, socialId = null)
        val kakao = member(3, SocialProvider.KAKAO)
        val members = SameEmailMembers(SAME, listOf(google, kakao, emailMember))

        assertThat(members.loginTarget { true }).isSameAs(emailMember)
        assertThat(members.passwordResetTarget()).isSameAs(emailMember)
        assertThat(members.temporaryPasswordTarget()).isSameAs(emailMember)
        assertThat(SameEmailMembers(SAME, listOf(google, kakao)).temporaryPasswordTarget()).isSameAs(google)
    }

    @Test
    fun `로그인은 비밀번호가 맞는 회원 중에서 고르고 맞는 첫 회원에서 비밀번호 비교를 멈춘다`() {
        val google = member(1, SocialProvider.GOOGLE)
        val emailMember = member(2, SocialProvider.EMAIL, socialId = null)
        val kakao = member(3, SocialProvider.KAKAO)
        val checked = mutableListOf<Long>()

        val target = SameEmailMembers(SAME, listOf(google, emailMember, kakao))
            .loginTarget { checked.add(it.id.value); it.id.value != 2L }

        assertThat(target).isSameAs(google)
        assertThat(checked).containsExactly(2L, 1L)
    }

    @Test
    fun `대체 주소 회원은 id가 작아도 로그인·재설정에서 빠지고 임시 비밀번호도 대체 주소가 아닌 회원이 먼저다`() {
        val placeholder = member(1, SocialProvider.KAKAO, email = "kakao_k-1@kakao.com", socialId = "k-1")
        val google = member(2, SocialProvider.GOOGLE, email = "kakao_k-1@kakao.com")
        val checked = mutableListOf<Long>()
        val members = SameEmailMembers(placeholder.email, listOf(placeholder, google))

        assertThat(members.loginTarget { checked.add(it.id.value); true }).isSameAs(google)
        assertThat(checked).containsExactly(2L)
        assertThat(members.passwordResetTarget()).isSameAs(google)
        assertThat(members.temporaryPasswordTarget()).isSameAs(google)
    }

    @Test
    fun `여럿이면 요청 주소와 영문 대소문자만 다른 회원으로 좁힌 뒤 고르고 악센트·전각만 다른 회원은 뺀다 (교차 리뷰 #1)`() {
        val accented = member(1, SocialProvider.EMAIL, email = "café@example.com", socialId = null)
        val fullWidth = member(2, SocialProvider.EMAIL, email = "ｃafe@example.com", socialId = null)
        val upperCase = member(3, SocialProvider.GOOGLE, email = "CAFE@Example.com")
        val checked = mutableListOf<Long>()
        val members = SameEmailMembers("cafe@EXAMPLE.com", listOf(accented, fullWidth, upperCase))

        assertThat(members.loginTarget { checked.add(it.id.value); true }).isSameAs(upperCase)
        assertThat(checked).containsExactly(3L)
        assertThat(members.passwordResetTarget()).isSameAs(upperCase)
        assertThat(members.temporaryPasswordTarget()).isSameAs(upperCase)
    }

    @Test
    fun `여럿인데 요청 주소와 같은 메일함의 회원이 없으면 지금 다건처럼 결과 건수 예외(500 C402)를 던진다 (교차 리뷰 #1)`() {
        val accented = member(1, SocialProvider.EMAIL, email = "café@example.com", socialId = null)
        val grave = member(2, SocialProvider.GOOGLE, email = "cafè@example.com")

        val failure = assertThrows<IncorrectResultSizeDataAccessException> {
            SameEmailMembers("cafe@example.com", listOf(accented, grave))
        }

        assertThat(listOf(failure.expectedSize, failure.actualSize)).containsExactly(1, 2)
    }

    @Test
    fun `한 명이면 메일함을 비교하지 않아 DB 콜레이션으로 찾은 회원 그대로다 (교차 리뷰 #1)`() {
        val accented = member(1, SocialProvider.EMAIL, email = "café@example.com", socialId = null)

        assertThat(SameEmailMembers("cafe@example.com", listOf(accented)).loginTarget { true }).isSameAs(accented)
    }

    private fun member(
        id: Long,
        provider: SocialProvider,
        email: String = SAME,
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

    private companion object {
        const val SAME = "same@example.com"
    }
}
