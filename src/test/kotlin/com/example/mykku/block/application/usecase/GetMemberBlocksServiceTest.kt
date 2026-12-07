package com.example.mykku.block.application.usecase

import com.example.mykku.block.application.dto.GetMemberBlocksQuery
import com.example.mykku.block.application.dto.MemberBlockResult
import com.example.mykku.block.application.port.output.MemberBlockRepository
import com.example.mykku.block.domain.entity.MemberBlock
import com.example.mykku.block.domain.vo.MemberBlockId
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("차단한 사용자 목록 서비스 단위 테스트 (BUG-44)")
class GetMemberBlocksServiceTest {

    @Mock
    private lateinit var memberBlockRepository: MemberBlockRepository

    @Mock
    private lateinit var memberRepository: MemberRepository

    @InjectMocks
    private lateinit var getMemberBlocksService: GetMemberBlocksService

    @Test
    @DisplayName("차단한 회원을 findByIds 한 번으로 읽고 findById 등 다른 회원 조회는 부르지 않는다")
    fun `getMemberBlocks - 차단한 회원을 findByIds 한 번으로 읽는다`() {
        givenBlocks(block(1, 20), block(2, 30), block(3, 40))
        whenever(memberRepository.findByIds(PKS)).thenReturn(listOf(member(40, "다른"), member(20, "처음")))

        getMemberBlocksService.getMemberBlocks(QUERY)

        verify(memberRepository).findByIds(PKS)
        verifyNoMoreInteractions(memberRepository)
    }

    @Test
    @DisplayName("결과는 findByIds가 준 순서가 아니라 차단 목록 순서이고 찾지 못한 회원은 memberId null·닉네임 \"\"·프로필 \"\"이다")
    fun `getMemberBlocks - 차단 목록 순서로 매핑하고 없는 회원은 대체값을 쓴다`() {
        givenBlocks(block(1, 20), block(2, 30), block(3, 40))
        whenever(memberRepository.findByIds(PKS)).thenReturn(listOf(member(40, null), member(20, "처음")))

        val result = getMemberBlocksService.getMemberBlocks(QUERY)

        assertThat(result.blocks).containsExactly(
            MemberBlockResult(1, "member20", "처음", "https://cdn.example.com/20.png", BLOCKED_AT),
            MemberBlockResult(2, null, "", "", BLOCKED_AT),
            MemberBlockResult(3, "member40", "", "https://cdn.example.com/40.png", BLOCKED_AT)
        )
        assertThat(result.totalCount).isEqualTo(3)
        assertThat(result.hasNext).isFalse()
    }

    @Test
    @DisplayName("차단한 회원이 없으면 회원을 조회하지 않는다")
    fun `getMemberBlocks - 빈 목록이면 회원을 조회하지 않는다`() {
        givenBlocks()

        val result = getMemberBlocksService.getMemberBlocks(QUERY)

        assertThat(result.blocks).isEmpty()
        verifyNoInteractions(memberRepository)
    }

    private fun givenBlocks(vararg blocks: MemberBlock) {
        whenever(memberBlockRepository.findAllByBlockerId(BLOCKER_PK, PAGEABLE))
            .thenReturn(PageImpl(blocks.toList(), PAGEABLE, blocks.size.toLong()))
    }

    private fun block(id: Long, blockedId: Long): MemberBlock =
        MemberBlock.reconstitute(MemberBlockId.of(id), BLOCKER_PK, blockedId, BLOCKED_AT, BLOCKED_AT)

    private fun member(id: Long, nickname: String?): Member =
        Member.reconstitute(
            id = id,
            memberId = "member$id",
            nickname = nickname,
            roleId = null,
            profileImage = "https://cdn.example.com/$id.png",
            provider = SocialProvider.GOOGLE,
            socialId = "social-$id",
            email = "member$id@example.com",
            password = null,
            emailVerified = false,
            createdAt = BLOCKED_AT,
            updatedAt = BLOCKED_AT
        )

    private companion object {
        const val BLOCKER_PK = 10L
        val PAGEABLE: PageRequest = PageRequest.of(0, 20)
        val QUERY = GetMemberBlocksQuery(BLOCKER_PK, PAGEABLE)
        val PKS = listOf(MemberPk.of(20), MemberPk.of(30), MemberPk.of(40))
        val BLOCKED_AT: LocalDateTime = LocalDateTime.of(2026, 11, 20, 12, 0, 3)
    }
}
