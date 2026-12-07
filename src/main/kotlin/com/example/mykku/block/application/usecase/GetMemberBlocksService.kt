package com.example.mykku.block.application.usecase

import com.example.mykku.block.application.dto.GetMemberBlocksQuery
import com.example.mykku.block.application.dto.MemberBlockListResult
import com.example.mykku.block.application.dto.MemberBlockResult
import com.example.mykku.block.application.port.input.GetMemberBlocksUseCase
import com.example.mykku.block.application.port.output.MemberBlockRepository
import com.example.mykku.block.domain.entity.MemberBlock
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetMemberBlocksService(
    private val memberBlockRepository: MemberBlockRepository,
    private val memberRepository: MemberRepository
) : GetMemberBlocksUseCase {

    override fun getMemberBlocks(query: GetMemberBlocksQuery): MemberBlockListResult {
        val page = memberBlockRepository.findAllByBlockerId(query.memberId, query.pageable)
        val blockedMembers = loadMembers(page.content.map { it.blockedId })

        return MemberBlockListResult(
            blocks = page.content.map { toResult(it, blockedMembers[it.blockedId]) },
            totalCount = page.totalElements,
            hasNext = page.hasNext()
        )
    }

    private fun loadMembers(memberIds: List<Long>): Map<Long, Member> {
        val memberPks = memberIds.distinct().map { MemberPk.of(it) }
        if (memberPks.isEmpty()) return emptyMap()
        return memberRepository.findByIds(memberPks).associateBy { it.id.value }
    }

    private fun toResult(memberBlock: MemberBlock, blockedMember: Member?): MemberBlockResult =
        MemberBlockResult.from(
            memberBlock,
            blockedMember?.memberId,
            blockedMember?.nickname ?: "",
            blockedMember?.profileImage ?: ""
        )
}
