package com.example.mykku.preference.adapter.output.persistence

import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import com.example.mykku.preference.adapter.output.persistence.entity.MemberMoodPreferenceJpaEntity
import com.example.mykku.preference.adapter.output.persistence.repository.MemberMoodPreferenceJpaRepository
import com.example.mykku.preference.domain.entity.MemberPreference
import com.example.mykku.preference.domain.vo.MoodType
import com.example.mykku.preference.domain.vo.PreferenceCategory
import org.springframework.stereotype.Component

@Component
class MoodPreferenceRepositoryAdapter(
    private val jpaRepository: MemberMoodPreferenceJpaRepository,
    memberJpaRepository: MemberJpaRepository
) : PreferenceRepositoryAdapter<MoodType, MemberMoodPreferenceJpaEntity>(
    PreferenceCategory.MOOD, jpaRepository, memberJpaRepository
) {

    override fun findEntitiesByMemberId(memberId: Long): List<MemberMoodPreferenceJpaEntity> =
        jpaRepository.findByMemberId(memberId)

    override fun deleteEntitiesByMemberId(memberId: Long) {
        jpaRepository.deleteByMemberId(memberId)
    }

    override fun toEntity(
        preference: MemberPreference<MoodType>,
        member: MemberJpaEntity
    ): MemberMoodPreferenceJpaEntity =
        MemberMoodPreferenceJpaEntity.fromDomain(preference, member)

    override fun toDomain(entity: MemberMoodPreferenceJpaEntity): MemberPreference<MoodType> = entity.toDomain()
}
