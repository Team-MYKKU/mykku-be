package com.example.mykku.role.adapter.output.persistence

import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import com.example.mykku.role.application.port.output.MemberRoleRepository
import com.example.mykku.role.application.port.output.MemberRoleWithRole
import com.example.mykku.role.domain.entity.MemberRole
import com.example.mykku.role.domain.vo.MemberRoleId
import com.example.mykku.role.domain.vo.RoleId
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.LocalDateTime

@Component
class MemberRoleRepositoryAdapter(
    private val clock: Clock,
    private val jpaRepository: MemberRoleJpaRepository
) : MemberRoleRepository {

    companion object {
        private const val INSERTED_ROW_COUNT = 1
        private const val CHECKED_ROW_COUNT = 1
    }

    override fun saveIfAbsent(memberId: Long, roleId: RoleId): Boolean {
        return jpaRepository.insertIfAbsent(memberId, roleId.value, LocalDateTime.now(clock)) == INSERTED_ROW_COUNT
    }

    override fun findById(id: MemberRoleId): MemberRole? {
        return jpaRepository.findByIdOrNull(id.value)?.toDomain()
    }

    override fun findHeldRoleIds(memberId: Long, roleIds: Collection<RoleId>): Set<RoleId> {
        if (roleIds.isEmpty()) return emptySet()
        return jpaRepository.findRoleIdsByMemberIdAndRoleIdIn(memberId, roleIds.map { it.value })
            .mapTo(mutableSetOf()) { RoleId.of(it) }
    }

    override fun findByMemberIdWithRole(memberId: Long): List<MemberRoleWithRole> {
        return jpaRepository.findByMemberIdWithRole(memberId).map { entity ->
            MemberRoleWithRole(
                memberRole = entity.toDomain(),
                role = entity.role.toDomain()
            )
        }
    }

    override fun findByMemberIdAndRoleId(memberId: Long, roleId: RoleId): MemberRole? {
        return jpaRepository.findByMemberIdAndRoleId(memberId, roleId.value)?.toDomain()
    }

    override fun existsByRoleId(roleId: RoleId): Boolean {
        return jpaRepository.existsByRoleId(roleId.value)
    }

    override fun findUncheckedByMemberIdWithRole(memberId: Long): List<MemberRoleWithRole> {
        return jpaRepository.findUncheckedByMemberIdWithRole(memberId).map { entity ->
            MemberRoleWithRole(
                memberRole = entity.toDomain(),
                role = entity.role.toDomain()
            )
        }
    }

    override fun markChecked(id: MemberRoleId): Boolean {
        return jpaRepository.markChecked(id.value, LocalDateTime.now(clock)) == CHECKED_ROW_COUNT
    }
}
