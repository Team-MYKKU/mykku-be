package com.example.mykku.block.application.usecase

import com.example.mykku.block.application.dto.UnblockMemberCommand
import com.example.mykku.block.application.port.output.MemberBlockRepository
import com.example.mykku.block.exception.BlockErrorCode
import com.example.mykku.block.exception.BlockException
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.member.exception.MemberException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("사용자 차단 해제 서비스 단위 테스트")
class UnblockMemberServiceTest {

    @Mock
    private lateinit var memberBlockRepository: MemberBlockRepository

    @Mock
    private lateinit var memberRepository: MemberRepository

    @InjectMocks
    private lateinit var unblockMemberService: UnblockMemberService

    @Test
    @DisplayName("그 아이디의 회원이 없으면 MEMBER_NOT_FOUND이고 차단 저장소를 부르지 않는다")
    fun `unblockMember - 회원이 없으면 MEMBER_NOT_FOUND다`() {
        whenever(memberRepository.findByMemberId("nobody")).thenReturn(null)

        val exception = assertThrows<MemberException> { unblock("nobody") }

        assertThat(exception.errorCode).isEqualTo(MemberErrorCode.MEMBER_NOT_FOUND)
        verifyNoInteractions(memberBlockRepository)
    }

    @Test
    @DisplayName("회원은 있지만 내가 차단하지 않았으면 MEMBER_BLOCK_NOT_FOUND이고 차단 행을 지우지 않는다")
    fun `unblockMember - 차단하지 않은 회원이면 MEMBER_BLOCK_NOT_FOUND다`() {
        whenever(memberRepository.findByMemberId("target")).thenReturn(target())
        whenever(memberBlockRepository.existsByBlockerIdAndBlockedId(BLOCKER_PK, TARGET_PK)).thenReturn(false)

        val exception = assertThrows<BlockException> { unblock("target") }

        assertThat(exception.errorCode).isEqualTo(BlockErrorCode.MEMBER_BLOCK_NOT_FOUND)
        verify(memberBlockRepository, never()).deleteByBlockerIdAndBlockedId(any(), any())
    }

    @Test
    @DisplayName("내가 차단한 회원이면 내 회원 PK와 그 회원의 PK 순서로 차단 행을 지운다")
    fun `unblockMember - 차단자 PK와 피차단자 PK로 지운다`() {
        whenever(memberRepository.findByMemberId("target")).thenReturn(target())
        whenever(memberBlockRepository.existsByBlockerIdAndBlockedId(BLOCKER_PK, TARGET_PK)).thenReturn(true)

        unblock("target")

        verify(memberBlockRepository).deleteByBlockerIdAndBlockedId(BLOCKER_PK, TARGET_PK)
    }

    private fun unblock(memberId: String) =
        unblockMemberService.unblockMember(UnblockMemberCommand(blockerId = BLOCKER_PK, blockedMemberId = memberId))

    private fun target(): Member = Member.reconstitute(
        id = TARGET_PK,
        memberId = "target",
        nickname = "차단대상",
        roleId = null,
        profileImage = "",
        provider = SocialProvider.GOOGLE,
        socialId = "target-social",
        email = "target@example.com",
        password = null,
        emailVerified = true,
        createdAt = NOW,
        updatedAt = NOW
    )

    companion object {
        private const val BLOCKER_PK = 3L
        private const val TARGET_PK = 11L
        private val NOW = LocalDateTime.of(2026, 11, 20, 10, 0, 0)
    }
}
