package com.example.mykku.role.application.usecase

import com.example.mykku.role.application.dto.RoleResult
import com.example.mykku.role.application.port.output.RoleRepository
import com.example.mykku.role.domain.vo.RoleId
import org.springframework.stereotype.Component

@Component
class RepresentativeRoleReader(
    private val roleRepository: RoleRepository
) {
    fun read(roleId: Long?): RoleResult? =
        roleId?.let { roleRepository.findById(RoleId.of(it)) }?.let { RoleResult.from(it) }

    fun readAll(roleIds: Collection<Long>): Map<Long, RoleResult> {
        val ids = roleIds.distinct()
        if (ids.isEmpty()) return emptyMap()
        return roleRepository.findByIds(ids.map { RoleId.of(it) }).associate { it.id.value to RoleResult.from(it) }
    }
}
