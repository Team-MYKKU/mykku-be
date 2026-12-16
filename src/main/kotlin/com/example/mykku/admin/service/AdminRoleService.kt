package com.example.mykku.admin.service

import com.example.mykku.admin.dto.role.CreateRoleRequest
import com.example.mykku.admin.dto.role.UpdateRoleRequest
import com.example.mykku.common.util.AfterCommit
import com.example.mykku.role.adapter.input.web.MemberRoleResponse
import com.example.mykku.role.adapter.input.web.RoleResponse
import com.example.mykku.role.application.dto.AcquireRoleCommand
import com.example.mykku.role.application.dto.CreateRoleCommand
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
    fun getAllRoles(): List<RoleResponse> {
        return getRolesUseCase.getRoles().map { RoleResponse.from(it) }
    }

    @Transactional
    fun createRole(request: CreateRoleRequest): RoleResponse {
        val command = CreateRoleCommand(name = request.name, description = request.description)
        return RoleResponse.from(createRoleUseCase.execute(command))
    }

    @Transactional
    fun updateRole(roleId: Long, request: UpdateRoleRequest): RoleResponse {
        val command = UpdateRoleCommand(roleId = roleId, name = request.name, description = request.description)
        return RoleResponse.from(updateRoleUseCase.execute(command))
    }

    @Transactional
    fun deleteRole(roleId: Long) {
        deleteRoleUseCase.execute(roleId)
    }

    @Transactional
    fun assignRoleToMember(roleId: Long, memberPk: Long): MemberRoleResponse {
        val result = acquireRoleUseCase.acquireRole(AcquireRoleCommand(memberId = memberPk, roleId = roleId))
        AfterCommit.run { log.info(ASSIGNED, roleId, memberPk, result.acquired) }
        return MemberRoleResponse.from(result.memberRole)
    }

    companion object {
        private const val ASSIGNED = "admin assign role roleId={}, memberPk={}, acquired={}"
        private val log = LoggerFactory.getLogger(AdminRoleService::class.java)
    }
}
