package com.example.mykku.role.application.port.output

interface RoleHolderPort {
    fun requireMember(memberPk: Long)
    fun requireRepresentativeRoleId(memberPk: Long): Long?
    fun findRepresentativeRoleId(memberPk: Long): Long?
    fun assignRepresentativeRole(memberPk: Long, roleId: Long)
    fun assignRepresentativeRoleIfAbsent(memberPk: Long, roleId: Long): Boolean
    fun existsByRepresentativeRoleId(roleId: Long): Boolean
}
