package com.example.mykku.role.domain.entity

import com.example.mykku.common.time.DomainClock
import com.example.mykku.role.domain.vo.MemberRoleId
import com.example.mykku.role.domain.vo.RoleId
import java.time.LocalDateTime

class MemberRole private constructor(
    val id: MemberRoleId,
    val memberPk: Long,
    val roleId: RoleId,
    val checkedAt: LocalDateTime?,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {
    companion object {
        fun create(
            memberPk: Long,
            roleId: RoleId
        ): MemberRole {
            val now = DomainClock.now()
            return MemberRole(
                id = MemberRoleId(0),
                memberPk = memberPk,
                roleId = roleId,
                checkedAt = null,
                createdAt = now,
                updatedAt = now
            )
        }

        fun reconstitute(
            id: MemberRoleId,
            memberPk: Long,
            roleId: RoleId,
            checkedAt: LocalDateTime?,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): MemberRole = MemberRole(id, memberPk, roleId, checkedAt, createdAt, updatedAt)
    }
}
