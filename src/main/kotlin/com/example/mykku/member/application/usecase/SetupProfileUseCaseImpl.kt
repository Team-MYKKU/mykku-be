package com.example.mykku.member.application.usecase

import com.example.mykku.member.application.dto.MemberProfileResult
import com.example.mykku.member.application.dto.SetupProfileCommand
import com.example.mykku.member.application.port.input.SetupProfileUseCase
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.exception.MemberException
import com.example.mykku.role.application.usecase.RepresentativeRoleReader
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class SetupProfileUseCaseImpl(
    private val memberRepository: MemberRepository,
    private val representativeRoleReader: RepresentativeRoleReader
) : SetupProfileUseCase {

    override fun setupProfile(member: Member, command: SetupProfileCommand): MemberProfileResult {
        if (memberRepository.existsByMemberId(command.memberId)) {
            throw MemberException.memberIdAlreadyExists()
        }

        val latest = memberRepository.applyToLatest(member) { it.setupProfile(command.memberId, command.nickname) }
        val savedMember = memberRepository.save(latest)

        val roleResult = representativeRoleReader.read(savedMember.roleId)
        return MemberProfileResult.from(savedMember, roleResult)
    }
}
