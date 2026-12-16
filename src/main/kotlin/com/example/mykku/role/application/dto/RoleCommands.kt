package com.example.mykku.role.application.dto

import com.example.mykku.role.domain.entity.Role
import java.time.LocalDateTime

data class ChangeRepresentativeRoleCommand(
    val memberId: Long,
    val memberRoleId: Long
)

data class AcquireRoleCommand(
    val memberId: Long,
    val roleId: Long
)

data class AcquireRoleResult(
    val acquired: Boolean,
    val memberRole: MemberRoleResult
)

data class RoleResult(
    val id: Long,
    val name: String,
    val description: String?
) {
    companion object {
        fun from(role: Role): RoleResult = RoleResult(role.id.value, role.name, role.description)
    }
}

data class MemberRoleResult(
    val id: Long,
    val role: RoleResult,
    val isRepresentative: Boolean,
    val earnedAt: LocalDateTime
)
