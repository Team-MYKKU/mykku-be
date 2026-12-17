package com.example.mykku.role.application.port.output

interface RoleHolderPort {
    fun requireMember(memberId: Long)
    fun requireRepresentativeRoleId(memberId: Long): Long?
    fun findRepresentativeRoleId(memberId: Long): Long?
    fun assignRepresentativeRole(memberId: Long, roleId: Long)
    fun assignRepresentativeRoleIfAbsent(memberId: Long, roleId: Long): Boolean
    fun existsByRepresentativeRoleId(roleId: Long): Boolean
}
