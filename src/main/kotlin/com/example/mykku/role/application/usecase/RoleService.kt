package com.example.mykku.role.application.usecase

import com.example.mykku.role.application.dto.AcquireRoleCommand
import com.example.mykku.role.application.dto.AcquireRoleResult
import com.example.mykku.role.application.dto.ChangeRepresentativeRoleCommand
import com.example.mykku.role.application.dto.MemberRoleResult
import com.example.mykku.role.application.dto.RoleResult
import com.example.mykku.role.application.port.input.AcquireRoleUseCase
import com.example.mykku.role.application.port.input.ChangeRepresentativeRoleUseCase
import com.example.mykku.role.application.port.input.GetMyRolesUseCase
import com.example.mykku.role.application.port.input.GetNewRolesUseCase
import com.example.mykku.role.application.port.input.GetRolesUseCase
import com.example.mykku.role.application.port.output.MemberRoleRepository
import com.example.mykku.role.application.port.output.MemberRoleWithRole
import com.example.mykku.role.application.port.output.RoleHolderPort
import com.example.mykku.role.application.port.output.RoleRepository
import com.example.mykku.role.domain.entity.MemberRole
import com.example.mykku.role.domain.entity.Role
import com.example.mykku.role.domain.vo.MemberRoleId
import com.example.mykku.role.domain.vo.RoleId
import com.example.mykku.role.exception.RoleException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class RoleService(
    private val memberRoleRepository: MemberRoleRepository,
    private val roleRepository: RoleRepository,
    private val roleHolderPort: RoleHolderPort
) : GetMyRolesUseCase, ChangeRepresentativeRoleUseCase, AcquireRoleUseCase, GetRolesUseCase, GetNewRolesUseCase {

    override fun getMyRoles(memberId: Long, representativeRoleId: Long?): List<MemberRoleResult> {
        val memberRolesWithRole = memberRoleRepository.findByMemberIdWithRole(memberId)

        return memberRolesWithRole.map { (memberRole, role) ->
            toMemberRoleResult(memberRole, role, representativeRoleId)
        }
    }

    override fun getRoles(): List<RoleResult> {
        return roleRepository.findAll().map { RoleResult.from(it) }
    }

    @Transactional
    override fun getNewRoles(memberId: Long, representativeRoleId: Long?): List<MemberRoleResult> {
        val unchecked = memberRoleRepository.findUncheckedByMemberIdWithRole(memberId)
        return claimUnchecked(unchecked).map { toMemberRoleResult(it.memberRole, it.role, representativeRoleId) }
    }

    @Transactional
    override fun acquireRole(command: AcquireRoleCommand): AcquireRoleResult {
        val role = roleRepository.findById(RoleId.of(command.roleId))
            ?: throw RoleException.roleNotFound()
        val currentRoleId = roleHolderPort.requireRepresentativeRoleId(command.memberId)

        val representativeRoleId = resolveRepresentativeRoleId(command.memberId, currentRoleId, role)
        val acquired = memberRoleRepository.saveIfAbsent(command.memberId, role.id)
        val memberRole = reloadUpsertedMemberRole(command.memberId, role.id)

        return AcquireRoleResult(acquired, toMemberRoleResult(memberRole, role, representativeRoleId))
    }

    @Transactional
    override fun changeRepresentativeRole(command: ChangeRepresentativeRoleCommand) {
        val memberRole = memberRoleRepository.findById(MemberRoleId.of(command.memberRoleId))
            ?: throw RoleException.memberRoleNotFound()

        if (memberRole.memberId != command.memberId) {
            throw RoleException.memberRoleUnauthorized()
        }

        val role = roleRepository.findById(memberRole.roleId)
            ?: throw RoleException.roleNotFound()

        roleHolderPort.requireMember(command.memberId)

        roleHolderPort.assignRepresentativeRole(command.memberId, role.id.value)
    }

    private fun claimUnchecked(unchecked: List<MemberRoleWithRole>): List<MemberRoleWithRole> =
        unchecked.filter { memberRoleRepository.markChecked(it.memberRole.id) }

    private fun reloadUpsertedMemberRole(memberId: Long, roleId: RoleId): MemberRole =
        memberRoleRepository.findByMemberIdAndRoleId(memberId, roleId) ?: throw RoleException.roleNotFound()

    private fun resolveRepresentativeRoleId(memberId: Long, currentRoleId: Long?, role: Role): Long? {
        currentRoleId?.let { return it }

        if (roleHolderPort.assignRepresentativeRoleIfAbsent(memberId, role.id.value)) return role.id.value
        return roleHolderPort.findRepresentativeRoleId(memberId)
    }

    private fun toMemberRoleResult(
        memberRole: MemberRole,
        role: Role,
        representativeRoleId: Long?
    ): MemberRoleResult {
        return MemberRoleResult(
            id = memberRole.id.value,
            role = RoleResult.from(role),
            isRepresentative = representativeRoleId == role.id.value,
            earnedAt = memberRole.createdAt
        )
    }
}
