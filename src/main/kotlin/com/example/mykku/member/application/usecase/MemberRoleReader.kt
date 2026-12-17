package com.example.mykku.member.application.usecase

import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.role.application.dto.RoleResult
import com.example.mykku.role.application.usecase.RepresentativeRoleReader
import org.springframework.stereotype.Component

@Component
class MemberRoleReader(
    private val memberRepository: MemberRepository,
    private val representativeRoleReader: RepresentativeRoleReader
) {
    fun findMembers(memberIds: Collection<Long>): Map<Long, Member> {
        val memberPks = memberIds.distinct().map { MemberPk.of(it) }
        if (memberPks.isEmpty()) return emptyMap()
        return memberRepository.findByIds(memberPks).associateBy { it.id.value }
    }

    fun findRoles(members: Collection<Member>): Map<Long, RoleResult> =
        representativeRoleReader.readAll(members.mapNotNull { it.roleId })
}
