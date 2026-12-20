package com.example.mykku.admin.service

import com.example.mykku.admin.dto.role.CreateRoleRequest
import com.example.mykku.admin.dto.role.UpdateRoleRequest
import com.example.mykku.common.util.AfterCommit
import com.example.mykku.role.application.dto.AcquireRoleCommand
import com.example.mykku.role.application.dto.CreateRoleCommand
import com.example.mykku.role.application.dto.MemberRoleResult
import com.example.mykku.role.application.dto.RoleResult
import com.example.mykku.role.application.dto.UpdateRoleCommand
import com.example.mykku.role.application.port.input.AcquireRoleUseCase
import com.example.mykku.role.application.port.input.CreateRoleUseCase
import com.example.mykku.role.application.port.input.DeleteRoleUseCase
import com.example.mykku.role.application.port.input.GetRolesUseCase
import com.example.mykku.role.application.port.input.UpdateRoleUseCase
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class AdminRoleService(
    private val createRoleUseCase: CreateRoleUseCase,
    private val updateRoleUseCase: UpdateRoleUseCase,
    private val deleteRoleUseCase: DeleteRoleUseCase,
    private val acquireRoleUseCase: AcquireRoleUseCase,
    private val getRolesUseCase: GetRolesUseCase
) {
    fun getAllRoles(): List<RoleResult> {
        return getRolesUseCase.getRoles()
    }

    @Transactional
    fun createRole(request: CreateRoleRequest): RoleResult {
        return createRoleUseCase.execute(CreateRoleCommand(name = request.name, description = request.description))
    }

    @Transactional
    fun updateRole(roleId: Long, request: UpdateRoleRequest): RoleResult {
        val command = UpdateRoleCommand(roleId = roleId, name = request.name, description = request.description)
        return updateRoleUseCase.execute(command)
    }

    @Transactional
    fun deleteRole(roleId: Long) {
        deleteRoleUseCase.execute(roleId)
    }

    @Transactional
    fun assignRoleToMember(roleId: Long, memberPk: Long): MemberRoleResult {
        val result = acquireRoleUseCase.acquireRole(AcquireRoleCommand(memberPk = memberPk, roleId = roleId))
        AfterCommit.run { log.info(ASSIGNED, roleId, memberPk, result.acquired) }
        return result.memberRole
    }

    companion object {
        private const val ASSIGNED = "admin assign role roleId={}, memberPk={}, acquired={}"
        private val log = LoggerFactory.getLogger(AdminRoleService::class.java)
    }
}
