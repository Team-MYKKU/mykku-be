package com.example.mykku.role.adapter.output.persistence

import com.example.mykku.role.adapter.output.persistence.entity.MemberRoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import com.example.mykku.role.adapter.output.persistence.repository.RoleJpaRepository
import com.example.mykku.role.application.port.output.MemberRoleRepository
import com.example.mykku.role.application.port.output.MemberRoleWithRole
import com.example.mykku.role.domain.entity.MemberRole
import com.example.mykku.role.domain.vo.MemberRoleId
import com.example.mykku.role.domain.vo.RoleId
import com.example.mykku.role.exception.RoleException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.LocalDateTime

@Component
class MemberRoleRepositoryAdapter(
    private val clock: Clock,
    private val jpaRepository: MemberRoleJpaRepository,
    private val roleJpaRepository: RoleJpaRepository
) : MemberRoleRepository {

    companion object {
        private const val INSERTED_ROW_COUNT = 1
    }

    override fun save(memberRole: MemberRole): MemberRole {
        val roleEntity = roleJpaRepository.findByIdOrNull(memberRole.roleId.value)
            ?: throw RoleException.roleNotFound()

        val entity = MemberRoleJpaEntity.fromDomain(memberRole, roleEntity)
        return jpaRepository.save(entity).toDomain()
    }

    override fun saveIfAbsent(memberId: Long, roleId: RoleId): Boolean {
        return jpaRepository.insertIfAbsent(memberId, roleId.value, LocalDateTime.now(clock)) == INSERTED_ROW_COUNT
    }

    override fun findById(id: MemberRoleId): MemberRole? {
        return jpaRepository.findByIdOrNull(id.value)?.toDomain()
    }

    override fun findByMemberId(memberId: Long): List<MemberRole> {
        return jpaRepository.findByMemberId(memberId).map { it.toDomain() }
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

    override fun delete(memberRole: MemberRole) {
        jpaRepository.findByIdOrNull(memberRole.id.value)?.let {
            jpaRepository.delete(it)
        }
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
        return jpaRepository.markChecked(id.value, LocalDateTime.now(clock)) == 1
    }
}
