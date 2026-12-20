package com.example.mykku.block.application.usecase

import ch.qos.logback.classic.Level
import com.example.mykku.block.application.dto.GetMemberBlocksQuery
import com.example.mykku.block.application.dto.MemberBlockResult
import com.example.mykku.block.application.port.output.MemberBlockRepository
import com.example.mykku.block.domain.entity.MemberBlock
import com.example.mykku.block.domain.vo.MemberBlockId
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import java.time.LocalDateTime

@DisplayName("차단한 사용자 목록 - 회원 행이 없을 때만 WARN을 남기고, 닉네임 없는 회원은 WARN 없이 빈 문자열이다 (READ-25)")
class GetMemberBlocksUseCaseImplWarnLogTest {

    private val memberBlockRepository = mock<MemberBlockRepository>()
    private val memberRepository = mock<MemberRepository>()
    private val service = GetMemberBlocksUseCaseImpl(memberBlockRepository, memberRepository)

    @Test
    @DisplayName("회원 행이 없는 차단만 WARN 한 줄을 남기고 값은 memberId null·닉네임 \"\"·프로필 \"\" 그대로다")
    fun `회원 없음만 WARN`() {
        givenBlocks(block(1, 20), block(2, 30), block(3, 40))
        whenever(memberRepository.findByIds(any())).thenReturn(listOf(member(20, "닉네임"), member(40, null)))

        val (blocks, warnings) = LogCapture(GetMemberBlocksUseCaseImpl::class.java).use { logs ->
            service.getMemberBlocks(QUERY).blocks to logs.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly(
            "차단 목록에서 차단한 회원을 찾지 못해 blockedMemberId를 null, 닉네임·프로필 이미지를 빈 문자열로 냅니다: blockId=2, blockedId=30"
        )
        assertThat(blocks).containsExactly(
            MemberBlockResult(1, "member20", "닉네임", PROFILE, BLOCKED_AT),
            MemberBlockResult(2, null, "", "", BLOCKED_AT),
            MemberBlockResult(3, "member40", "", PROFILE, BLOCKED_AT)
        )
    }

    @Test
    @DisplayName("닉네임 없는 회원만 있으면 WARN이 없다")
    fun `닉네임 없음은 WARN 없음`() {
        givenBlocks(block(1, 40))
        whenever(memberRepository.findByIds(any())).thenReturn(listOf(member(40, null)))

        val warnings = LogCapture(GetMemberBlocksUseCaseImpl::class.java).use { logs ->
            service.getMemberBlocks(QUERY)
            logs.messages(Level.WARN)
        }

        assertThat(warnings).isEmpty()
    }

    private fun givenBlocks(vararg blocks: MemberBlock) {
        whenever(memberBlockRepository.findAllByBlockerId(BLOCKER_PK, PAGEABLE))
            .thenReturn(PageImpl(blocks.toList(), PAGEABLE, blocks.size.toLong()))
    }

    private fun block(id: Long, blockedPk: Long): MemberBlock =
        MemberBlock.reconstitute(MemberBlockId.of(id), BLOCKER_PK, blockedPk, BLOCKED_AT, BLOCKED_AT)

    private fun member(pk: Long, nickname: String?): Member = Member.reconstitute(
        id = pk,
        memberId = "member$pk",
        nickname = nickname,
        roleId = null,
        profileImage = PROFILE,
        provider = SocialProvider.GOOGLE,
        socialId = "social$pk",
        email = "member$pk@example.com",
        password = null,
        emailVerified = false,
        createdAt = BLOCKED_AT
    )

    private companion object {
        const val BLOCKER_PK = 1L
        const val PROFILE = "https://cdn.example.com/profile.png"
        val PAGEABLE: PageRequest = PageRequest.of(0, 20)
        val QUERY = GetMemberBlocksQuery(BLOCKER_PK, PAGEABLE)
        val BLOCKED_AT: LocalDateTime = LocalDateTime.of(2026, 11, 1, 10, 0)
    }
}
