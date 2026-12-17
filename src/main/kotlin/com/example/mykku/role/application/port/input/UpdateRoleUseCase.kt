package com.example.mykku.role.application.port.input

import com.example.mykku.role.application.dto.RoleResult
import com.example.mykku.role.application.dto.UpdateRoleCommand

interface UpdateRoleUseCase {
    fun execute(command: UpdateRoleCommand): RoleResult
}
