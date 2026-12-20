package com.example.mykku.member.adapter.output.persistence

import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import com.example.mykku.member.application.dto.MemberIdentityItem
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.RoleJpaRepository
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository
import java.time.Clock
import java.time.LocalDateTime

@Repository
class MemberRepositoryAdapter(
    private val clock: Clock,
    private val memberJpaRepository: MemberJpaRepository,
    private val roleJpaRepository: RoleJpaRepository
) : MemberRepository {

    override fun save(member: Member): Member {
        val existingEntity =
            if (member.id.value != 0L) memberJpaRepository.findById(member.id.value).orElse(null) else null
        val role = member.roleId?.let { resolveRole(existingEntity, it) }

        val entityToSave = if (existingEntity != null) {
            existingEntity.updateFromDomain(member)
            if (role != null) {
                existingEntity.role = role
            }
            existingEntity
        } else {
            MemberJpaEntity.fromDomain(member, role)
        }

        return memberJpaRepository.save(entityToSave).toDomain()
    }

    private fun resolveRole(existingEntity: MemberJpaEntity?, roleId: Long): RoleJpaEntity? =
        existingEntity?.role?.takeIf { it.id == roleId } ?: roleJpaRepository.findByIdOrNull(roleId)

    override fun assignRole(id: MemberPk, roleId: Long) {
        memberJpaRepository.assignRole(id.value, roleId, LocalDateTime.now(clock))
    }

    override fun assignRoleIfAbsent(id: MemberPk, roleId: Long): Boolean {
        return memberJpaRepository.assignRoleIfAbsent(id.value, roleId, LocalDateTime.now(clock)) == 1
    }

    override fun updatePassword(id: MemberPk, encodedPassword: String): Boolean {
        return memberJpaRepository.updatePassword(id.value, encodedPassword, LocalDateTime.now(clock)) == 1
    }

    override fun updateTester(id: MemberPk, isTester: Boolean): Boolean {
        return memberJpaRepository.updateTester(id.value, isTester, LocalDateTime.now(clock)) == 1
    }

    override fun findTesters(limit: Int): List<Member> {
        return memberJpaRepository.findAllByIsTesterTrueOrderByIdAsc(PageRequest.of(0, limit)).map { it.toDomain() }
    }

    override fun findById(id: MemberPk): Member? {
        return memberJpaRepository.findById(id.value).orElse(null)?.toDomain()
    }

    override fun findByIds(ids: List<MemberPk>): List<Member> {
        if (ids.isEmpty()) return emptyList()
        return memberJpaRepository.findAllById(ids.map { it.value }).map { it.toDomain() }
    }

    override fun findIdentitiesByIds(ids: List<MemberPk>): List<MemberIdentityItem> {
        if (ids.isEmpty()) return emptyList()
        return memberJpaRepository.findIdentitiesByIdIn(ids.map { it.value })
    }

    override fun findByProviderAndSocialId(provider: SocialProvider, socialId: String): Member? {
        return memberJpaRepository.findByProviderAndSocialId(provider, socialId)?.toDomain()
    }

    override fun existsByNickname(nickname: String): Boolean {
        return memberJpaRepository.existsByNickname(nickname)
    }

    override fun existsByEmail(email: String): Boolean {
        return memberJpaRepository.existsByEmail(email)
    }

    override fun existsByRoleId(roleId: Long): Boolean {
        return memberJpaRepository.existsByRoleId(roleId)
    }

    override fun findByEmail(email: String): Member? {
        return memberJpaRepository.findByEmail(email)?.toDomain()
    }

    override fun existsByMemberId(memberId: String): Boolean {
        return memberJpaRepository.existsByMemberId(memberId)
    }

    override fun existsByMemberIdExcludingId(memberId: String, id: MemberPk): Boolean {
        return memberJpaRepository.existsByMemberIdAndIdNot(memberId, id.value)
    }

    override fun findByMemberId(memberId: String): Member? {
        return memberJpaRepository.findByMemberId(memberId)?.toDomain()
    }

    override fun findByMemberIds(memberIds: List<String>): List<Member> {
        if (memberIds.isEmpty()) return emptyList()
        return memberJpaRepository.findAllByMemberIdIn(memberIds).map { it.toDomain() }
    }

    override fun search(keyword: String?, pageable: Pageable): Page<Member> {
        val trimmed = keyword?.trim()
        val page = if (trimmed.isNullOrEmpty()) {
            memberJpaRepository.findAllByOrderByCreatedAtDescIdDesc(pageable)
        } else {
            memberJpaRepository.findByMemberIdContainingOrNicknameContainingOrEmailContainingOrderByCreatedAtDescIdDesc(
                trimmed,
                trimmed,
                trimmed,
                pageable
            )
        }
        return page.map { it.toDomain() }
    }

    override fun deleteById(id: MemberPk) {
        memberJpaRepository.deleteById(id.value)
    }
}
