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

    override fun requireMember(memberPk: Long) {
        findMember(memberPk)
    }

    override fun requireRepresentativeRoleId(memberPk: Long): Long? = findMember(memberPk).roleId

    override fun findRepresentativeRoleId(memberPk: Long): Long? =
        memberRepository.findById(MemberPk.of(memberPk))?.roleId

    override fun assignRepresentativeRole(memberPk: Long, roleId: Long) {
        memberRepository.assignRole(MemberPk.of(memberPk), roleId)
    }

    override fun assignRepresentativeRoleIfAbsent(memberPk: Long, roleId: Long): Boolean =
        memberRepository.assignRoleIfAbsent(MemberPk.of(memberPk), roleId)

    override fun existsByRepresentativeRoleId(roleId: Long): Boolean = memberRepository.existsByRoleId(roleId)

    private fun findMember(memberPk: Long): Member =
        memberRepository.findById(MemberPk.of(memberPk)) ?: throw MemberException.memberNotFound()
}
