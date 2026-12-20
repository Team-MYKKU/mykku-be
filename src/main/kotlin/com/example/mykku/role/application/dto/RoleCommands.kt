package com.example.mykku.role.application.dto

data class ChangeRepresentativeRoleCommand(
    val memberPk: Long,
    val memberRoleId: Long
)

data class CreateRoleCommand(
    val name: String,
    val description: String?
)

data class UpdateRoleCommand(
    val roleId: Long,
    val name: String,
    val description: String?
)

data class AcquireRoleCommand(
    val memberPk: Long,
    val roleId: Long
)
