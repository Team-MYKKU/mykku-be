package com.example.mykku.role.application.usecase

import com.example.mykku.role.application.dto.CreateRoleCommand
import com.example.mykku.role.application.dto.RoleResult
import com.example.mykku.role.application.dto.UpdateRoleCommand
import com.example.mykku.role.application.port.input.CreateRoleUseCase
import com.example.mykku.role.application.port.input.DeleteRoleUseCase
import com.example.mykku.role.application.port.input.UpdateRoleUseCase
import com.example.mykku.role.application.port.output.AwardConditionRolePort
import com.example.mykku.role.application.port.output.MemberRoleRepository
import com.example.mykku.role.application.port.output.RoleHolderPort
import com.example.mykku.role.application.port.output.RoleRepository
import com.example.mykku.role.domain.entity.Role
import com.example.mykku.role.domain.vo.RoleId
import com.example.mykku.role.exception.RoleException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class RoleManagementService(
    private val roleRepository: RoleRepository,
    private val memberRoleRepository: MemberRoleRepository,
    private val roleHolderPort: RoleHolderPort,
    private val awardConditionRolePort: AwardConditionRolePort
) : CreateRoleUseCase, UpdateRoleUseCase, DeleteRoleUseCase {

    override fun execute(command: CreateRoleCommand): RoleResult {
        val saved = roleRepository.save(Role.create(name = command.name, description = command.description))
        return RoleResult.from(saved)
    }

    override fun execute(command: UpdateRoleCommand): RoleResult {
        val role = findRole(command.roleId)
        if (role.name != command.name) {
            requireNotAwardConditionKey(role.name)
        }
        val saved = roleRepository.save(role.updateInfo(name = command.name, description = command.description))
        return RoleResult.from(saved)
    }

    override fun execute(roleId: Long) {
        val role = findRole(roleId)
        requireNotAwardConditionKey(role.name)
        if (roleHolderPort.existsByRepresentativeRoleId(roleId)) {
            throw RoleException.roleInUse()
        }
        if (memberRoleRepository.existsByRoleId(role.id)) {
            throw RoleException.roleInUse()
        }
        roleRepository.delete(role)
    }

    private fun findRole(roleId: Long): Role =
        roleRepository.findById(RoleId.of(roleId)) ?: throw RoleException.roleNotFound()

    private fun requireNotAwardConditionKey(roleName: String) {
        if (awardConditionRolePort.isAwardConditionKey(roleName)) {
            throw RoleException.roleNameIsAwardConditionKey()
        }
    }
}
