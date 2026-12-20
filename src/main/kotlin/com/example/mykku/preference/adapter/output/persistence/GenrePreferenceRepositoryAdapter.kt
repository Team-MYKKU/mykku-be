package com.example.mykku.preference.adapter.output.persistence

import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import com.example.mykku.preference.adapter.output.persistence.entity.MemberGenrePreferenceJpaEntity
import com.example.mykku.preference.adapter.output.persistence.repository.MemberGenrePreferenceJpaRepository
import com.example.mykku.preference.domain.entity.MemberPreference
import com.example.mykku.preference.domain.vo.GenreType
import com.example.mykku.preference.domain.vo.PreferenceCategory
import org.springframework.stereotype.Component

@Component
class GenrePreferenceRepositoryAdapter(
    private val jpaRepository: MemberGenrePreferenceJpaRepository,
    memberJpaRepository: MemberJpaRepository
) : PreferenceRepositoryAdapter<GenreType, MemberGenrePreferenceJpaEntity>(
    PreferenceCategory.GENRE, jpaRepository, memberJpaRepository
) {

    override fun findEntitiesByMemberId(memberPk: Long): List<MemberGenrePreferenceJpaEntity> =
        jpaRepository.findByMemberId(memberPk)

    override fun deleteEntitiesByMemberId(memberPk: Long) {
        jpaRepository.deleteByMemberId(memberPk)
    }

    override fun toEntity(
        preference: MemberPreference<GenreType>,
        member: MemberJpaEntity
    ): MemberGenrePreferenceJpaEntity =
        MemberGenrePreferenceJpaEntity.fromDomain(preference, member)

    override fun toDomain(entity: MemberGenrePreferenceJpaEntity): MemberPreference<GenreType> = entity.toDomain()
}
