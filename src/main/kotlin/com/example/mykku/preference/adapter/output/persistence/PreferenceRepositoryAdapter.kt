package com.example.mykku.preference.adapter.output.persistence

import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import com.example.mykku.preference.application.port.output.PreferenceRepository
import com.example.mykku.preference.domain.entity.MemberPreference
import com.example.mykku.preference.domain.vo.PreferenceCategory
import org.springframework.data.jpa.repository.JpaRepository

abstract class PreferenceRepositoryAdapter<T : Enum<T>, E : Any>(
    final override val category: PreferenceCategory<T>,
    private val jpaRepository: JpaRepository<E, Long>,
    private val memberJpaRepository: MemberJpaRepository
) : PreferenceRepository<T> {

    protected abstract fun findEntitiesByMemberId(memberId: Long): List<E>
    protected abstract fun deleteEntitiesByMemberId(memberId: Long)
    protected abstract fun toEntity(preference: MemberPreference<T>, member: MemberJpaEntity): E
    protected abstract fun toDomain(entity: E): MemberPreference<T>

    override fun saveAll(preferences: List<MemberPreference<T>>): List<MemberPreference<T>> {
        if (preferences.isEmpty()) return emptyList()

        val memberId = preferences.first().memberId
        require(preferences.all { it.memberId == memberId }) { "Preferences must belong to one member: $memberId" }
        val member = memberJpaRepository.findById(memberId).orElseThrow {
            IllegalArgumentException("Member not found: $memberId")
        }

        val entities = preferences.map { toEntity(it, member) }
        return jpaRepository.saveAll(entities).map { toDomain(it) }
    }

    override fun findByMemberId(memberId: Long): List<MemberPreference<T>> =
        findEntitiesByMemberId(memberId).map { toDomain(it) }

    override fun deleteByMemberId(memberId: Long) {
        deleteEntitiesByMemberId(memberId)
    }
}
