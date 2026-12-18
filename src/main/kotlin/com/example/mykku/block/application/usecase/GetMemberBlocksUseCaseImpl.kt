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
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetMemberBlocksUseCaseImpl(
    private val memberBlockRepository: MemberBlockRepository,
    private val memberRepository: MemberRepository
) : GetMemberBlocksUseCase {

    override fun getMemberBlocks(query: GetMemberBlocksQuery): MemberBlockListResult {
        val page = memberBlockRepository.findAllByBlockerId(query.memberPk, query.pageable)
        val blockedMembers = loadMembers(page.content.map { it.blockedPk })

        return MemberBlockListResult(
            blocks = page.content.map { toResult(it, blockedMembers[it.blockedPk] ?: missingBlockedMember(it)) },
            totalCount = page.totalElements,
            hasNext = page.hasNext()
        )
    }

    private fun loadMembers(memberPks: List<Long>): Map<Long, Member> {
        val memberPks = memberPks.distinct().map { MemberPk.of(it) }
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

    private fun missingBlockedMember(memberBlock: MemberBlock): Member? {
        log.warn(MISSING_MEMBER, memberBlock.requireId().value, memberBlock.blockedPk)
        return null
    }

    companion object {
        private val log = LoggerFactory.getLogger(GetMemberBlocksUseCaseImpl::class.java)
        private const val MISSING_MEMBER = "차단 목록에서 차단한 회원을 찾지 못해 blockedMemberId를 null, " +
            "닉네임·프로필 이미지를 빈 문자열로 냅니다: blockId={}, blockedId={}"
    }
}
