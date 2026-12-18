package com.example.mykku.block.application.usecase

import com.example.mykku.block.application.dto.BlockMemberCommand
import com.example.mykku.block.application.dto.MemberBlockResult
import com.example.mykku.block.application.port.input.BlockMemberUseCase
import com.example.mykku.block.application.port.output.MemberBlockRepository
import com.example.mykku.block.domain.entity.MemberBlock
import com.example.mykku.block.exception.BlockException
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.exception.MemberException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class BlockMemberUseCaseImpl(
    private val memberBlockRepository: MemberBlockRepository,
    private val memberRepository: MemberRepository
) : BlockMemberUseCase {

    override fun blockMember(command: BlockMemberCommand): MemberBlockResult {
        val blockedMember = memberRepository.findByMemberId(command.blockedMemberId)
            ?: throw MemberException.memberNotFound()

        validateBlockable(command, blockedMember)

        val savedBlock = saveMemberBlock(command, blockedMember)

        return MemberBlockResult.from(
            savedBlock,
            blockedMember.memberId,
            blockedMember.nickname,
            blockedMember.profileImage
        )
    }

    private fun validateBlockable(command: BlockMemberCommand, blockedMember: Member) {
        if (command.blockerId == blockedMember.id.value) {
            throw BlockException.cannotBlockSelf()
        }

        if (memberBlockRepository.existsByBlockerIdAndBlockedId(command.blockerId, blockedMember.id.value)) {
            throw BlockException.memberAlreadyBlocked()
        }
    }

    private fun saveMemberBlock(command: BlockMemberCommand, blockedMember: Member): MemberBlock {
        val memberBlock = MemberBlock.create(
            blockerId = command.blockerId,
            blockedId = blockedMember.id.value
        )

        return memberBlockRepository.save(memberBlock)
    }
}
