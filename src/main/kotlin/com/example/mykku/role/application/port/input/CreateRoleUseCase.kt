package com.example.mykku.role.application.port.input

import com.example.mykku.role.application.dto.CreateRoleCommand
import com.example.mykku.role.application.dto.RoleResult

interface CreateRoleUseCase {
    fun execute(command: CreateRoleCommand): RoleResult
}
