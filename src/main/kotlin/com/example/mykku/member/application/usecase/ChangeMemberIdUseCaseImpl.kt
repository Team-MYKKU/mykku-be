package com.example.mykku.member.application.usecase

import com.example.mykku.member.application.dto.ChangeMemberIdCommand
import com.example.mykku.member.application.dto.MemberProfileResult
import com.example.mykku.member.application.port.input.ChangeMemberIdUseCase
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.exception.MemberException
import com.example.mykku.role.application.usecase.RepresentativeRoleReader
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class ChangeMemberIdUseCaseImpl(
    private val memberRepository: MemberRepository,
    private val representativeRoleReader: RepresentativeRoleReader
) : ChangeMemberIdUseCase {

    override fun changeMemberId(member: Member, command: ChangeMemberIdCommand): MemberProfileResult {
        if (memberRepository.existsByMemberIdExcludingId(command.memberId, member.id)) {
            throw MemberException.memberIdAlreadyExists()
        }

        val latest = memberRepository.applyToLatest(member) { it.changeMemberId(command.memberId) }
        val savedMember = memberRepository.save(latest)

        val roleResult = representativeRoleReader.read(savedMember.roleId)
        return MemberProfileResult.from(savedMember, roleResult)
    }
}
