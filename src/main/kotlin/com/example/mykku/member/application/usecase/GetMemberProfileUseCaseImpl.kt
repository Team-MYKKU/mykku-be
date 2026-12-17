package com.example.mykku.member.application.usecase

import com.example.mykku.member.application.dto.MemberProfileResult
import com.example.mykku.member.application.port.input.GetMemberProfileUseCase
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.role.application.usecase.RepresentativeRoleReader
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetMemberProfileUseCaseImpl(
    private val representativeRoleReader: RepresentativeRoleReader
) : GetMemberProfileUseCase {

    override fun getMyProfile(member: Member): MemberProfileResult {
        return MemberProfileResult.from(member, representativeRoleReader.read(member.roleId))
    }
}
