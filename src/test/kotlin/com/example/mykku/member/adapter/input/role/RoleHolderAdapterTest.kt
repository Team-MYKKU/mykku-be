package com.example.mykku.member.adapter.input.role

import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.member.exception.MemberException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@DisplayName("칭호가 쓰는 회원 위임 어댑터 단위 테스트 (ARCH-19 ⑤)")
class RoleHolderAdapterTest {

    private val memberRepository: MemberRepository = mock()
    private val adapter = RoleHolderAdapter(memberRepository)

    @Test
    @DisplayName("회원이 없으면 requireMember와 requireRepresentativeRoleId는 MB001을 던진다")
    fun `없는 회원은 MB001`() {
        listOf<() -> Unit>({ adapter.requireMember(PK) }, { adapter.requireRepresentativeRoleId(PK) }).forEach {
            assertThatThrownBy(it).isInstanceOf(MemberException::class.java)
                .extracting("errorCode").isEqualTo(MemberErrorCode.MEMBER_NOT_FOUND)
        }
    }

    @Test
    @DisplayName(
        "requireRepresentativeRoleId는 회원 조회 결과의 role_id이고, findRepresentativeRoleId는 role_id만 읽는 조회 결과다 " +
            "(회원이 없으면 null, BUG-55)"
    )
    fun `대표 칭호 id는 회원의 role_id다`() {
        whenever(memberRepository.findById(MemberPk.of(PK))).thenReturn(member(ROLE_ID))
        whenever(memberRepository.findRoleIdById(MemberPk.of(PK))).thenReturn(ROLE_ID)
        whenever(memberRepository.findRoleIdById(MemberPk.of(OTHER_PK))).thenReturn(null)

        assertThat(adapter.requireRepresentativeRoleId(PK)).isEqualTo(ROLE_ID)
        assertThat(adapter.findRepresentativeRoleId(PK)).isEqualTo(ROLE_ID)
        assertThat(adapter.findRepresentativeRoleId(OTHER_PK)).isNull()
    }

    @Test
    @DisplayName("대표 칭호 지정·조건부 지정·사용 여부는 회원 저장소의 같은 메서드에 그대로 위임한다")
    fun `대표 칭호 쓰기는 회원 저장소에 위임한다`() {
        whenever(memberRepository.assignRoleIfAbsent(MemberPk.of(PK), ROLE_ID)).thenReturn(true)
        whenever(memberRepository.existsByRoleId(ROLE_ID)).thenReturn(true)

        adapter.assignRepresentativeRole(PK, ROLE_ID)

        verify(memberRepository).assignRole(MemberPk.of(PK), ROLE_ID)
        assertThat(adapter.assignRepresentativeRoleIfAbsent(PK, ROLE_ID)).isTrue()
        assertThat(adapter.existsByRepresentativeRoleId(ROLE_ID)).isTrue()
    }

    private fun member(roleId: Long?): Member = Member.reconstitute(
        id = PK,
        memberId = "member",
        nickname = "회원",
        roleId = roleId,
        profileImage = "",
        provider = SocialProvider.EMAIL,
        socialId = null,
        email = "member@example.com",
        password = "encoded",
        emailVerified = true,
        createdAt = LocalDateTime.of(2026, 12, 1, 9, 0)
    )

    private companion object {
        const val PK = 7L
        const val OTHER_PK = 8L
        const val ROLE_ID = 3L
    }
}
