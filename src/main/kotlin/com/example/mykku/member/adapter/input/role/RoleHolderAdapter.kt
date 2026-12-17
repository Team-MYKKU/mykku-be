package com.example.mykku.member.adapter.input.role

import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.exception.MemberException
import com.example.mykku.role.application.port.output.RoleHolderPort
import org.springframework.stereotype.Component

@Component
class RoleHolderAdapter(
    private val memberRepository: MemberRepository
) : RoleHolderPort {

    override fun requireMember(memberId: Long) {
        findMember(memberId)
    }

    override fun requireRepresentativeRoleId(memberId: Long): Long? = findMember(memberId).roleId

    override fun findRepresentativeRoleId(memberId: Long): Long? =
        memberRepository.findById(MemberPk.of(memberId))?.roleId

    override fun assignRepresentativeRole(memberId: Long, roleId: Long) {
        memberRepository.assignRole(MemberPk.of(memberId), roleId)
    }

    override fun assignRepresentativeRoleIfAbsent(memberId: Long, roleId: Long): Boolean =
        memberRepository.assignRoleIfAbsent(MemberPk.of(memberId), roleId)

    override fun existsByRepresentativeRoleId(roleId: Long): Boolean = memberRepository.existsByRoleId(roleId)

    private fun findMember(memberId: Long): Member =
        memberRepository.findById(MemberPk.of(memberId)) ?: throw MemberException.memberNotFound()
}
