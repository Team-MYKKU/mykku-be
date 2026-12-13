package com.example.mykku.admin.service

import com.example.mykku.admin.config.AdminOfficialAccountProperties
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.admin.exception.OfficialAccountException
import com.example.mykku.admin.exception.OfficialAccountProblem
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@DisplayName("어드민 공식 계정 조회 단위 테스트")
class AdminOfficialAccountTest {

    private val properties = AdminOfficialAccountProperties()
    private val memberRepository: MemberRepository = mock()
    private val officialAccount = AdminOfficialAccount(properties, memberRepository)

    @Test
    @DisplayName("설정값이 비었거나 공백뿐이면 회원을 찾지 않고 NOT_CONFIGURED이고, 쓰기는 AD101로 막는다")
    fun `설정이 비면 NOT_CONFIGURED`() {
        listOf("", "   ").forEach { configured ->
            properties.memberId = configured

            assertThat(officialAccount.status().problem).isEqualTo(OfficialAccountProblem.NOT_CONFIGURED)
            assertProblem(OfficialAccountProblem.NOT_CONFIGURED)
        }
        verifyNoInteractions(memberRepository)
    }

    @Test
    @DisplayName("설정한 아이디의 회원이 없으면 MEMBER_NOT_FOUND이고 설정한 아이디를 함께 보여 준다")
    fun `회원이 없으면 MEMBER_NOT_FOUND`() {
        properties.memberId = " official "

        val status = officialAccount.status()

        assertThat(status.problem).isEqualTo(OfficialAccountProblem.MEMBER_NOT_FOUND)
        assertThat(status.configuredMemberId).isEqualTo("official")
        assertThat(status.memberId).isNull()
        assertProblem(OfficialAccountProblem.MEMBER_NOT_FOUND)
    }

    @Test
    @DisplayName("회원의 닉네임이 없어 프로필이 미완성이면 PROFILE_INCOMPLETE다")
    fun `프로필 미완성이면 PROFILE_INCOMPLETE`() {
        properties.memberId = "official"
        whenever(memberRepository.findByMemberId("official")).thenReturn(member(nickname = null))

        assertThat(officialAccount.status().problem).isEqualTo(OfficialAccountProblem.PROFILE_INCOMPLETE)
        assertProblem(OfficialAccountProblem.PROFILE_INCOMPLETE)
    }

    @Test
    @DisplayName("프로필이 완성된 회원이면 ready이고 그 회원의 아이디·닉네임을 주며, 그 아이디로 쓴 글만 공식 글로 본다")
    fun `프로필이 완성된 회원이면 ready`() {
        properties.memberId = "official"
        val member = member(nickname = "공식")
        whenever(memberRepository.findByMemberId("official")).thenReturn(member)

        val status = officialAccount.status()

        assertThat(status.ready).isTrue()
        assertThat(listOf(status.memberId, status.nickname)).containsExactly("official", "공식")
        assertThat(listOf(status.isAuthorOf("official"), status.isAuthorOf("other"), status.isAuthorOf(null)))
            .containsExactly(true, false, false)
        assertThat(officialAccount.requireMember()).isSameAs(member)
    }

    private fun assertProblem(problem: OfficialAccountProblem) {
        val exception = assertThrows<OfficialAccountException> { officialAccount.requireMember() }
        assertThat(exception.errorCode).isEqualTo(AdminErrorCode.INVALID_REQUEST)
        assertThat(exception.problem).isEqualTo(problem)
    }

    private fun member(nickname: String?): Member = Member.reconstitute(
        id = 7L,
        memberId = "official",
        nickname = nickname,
        roleId = null,
        profileImage = "",
        provider = SocialProvider.EMAIL,
        socialId = null,
        email = "official-test@example.com",
        password = "encoded",
        emailVerified = true,
        createdAt = NOW,
        updatedAt = NOW
    )

    private companion object {
        val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
