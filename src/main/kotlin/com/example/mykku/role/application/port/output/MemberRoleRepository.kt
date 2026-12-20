package com.example.mykku.role.application.port.output

import com.example.mykku.role.domain.entity.MemberRole
import com.example.mykku.role.domain.entity.Role
import com.example.mykku.role.domain.vo.MemberRoleId
import com.example.mykku.role.domain.vo.RoleId

interface MemberRoleRepository {
    fun saveIfAbsent(memberPk: Long, roleId: RoleId): Boolean
    fun findById(id: MemberRoleId): MemberRole?
    fun findHeldRoleIds(memberPk: Long, roleIds: Collection<RoleId>): Set<RoleId>
    fun findByMemberIdWithRole(memberPk: Long): List<MemberRoleWithRole>
    fun findByMemberIdAndRoleId(memberPk: Long, roleId: RoleId): MemberRole?
    fun existsByRoleId(roleId: RoleId): Boolean
    fun findUncheckedByMemberIdWithRole(memberPk: Long): List<MemberRoleWithRole>
    fun markChecked(id: MemberRoleId): Boolean
}

data class MemberRoleWithRole(
    val memberRole: MemberRole,
    val role: Role
)
