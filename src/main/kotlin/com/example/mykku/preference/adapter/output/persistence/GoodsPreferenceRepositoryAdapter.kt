package com.example.mykku.preference.adapter.output.persistence

import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import com.example.mykku.preference.adapter.output.persistence.entity.MemberGoodsPreferenceJpaEntity
import com.example.mykku.preference.adapter.output.persistence.repository.MemberGoodsPreferenceJpaRepository
import com.example.mykku.preference.domain.entity.MemberPreference
import com.example.mykku.preference.domain.vo.GoodsType
import com.example.mykku.preference.domain.vo.PreferenceCategory
import org.springframework.stereotype.Component

@Component
class GoodsPreferenceRepositoryAdapter(
    private val jpaRepository: MemberGoodsPreferenceJpaRepository,
    memberJpaRepository: MemberJpaRepository
) : PreferenceRepositoryAdapter<GoodsType, MemberGoodsPreferenceJpaEntity>(
    PreferenceCategory.GOODS, jpaRepository, memberJpaRepository
) {

    override fun findEntitiesByMemberId(memberPk: Long): List<MemberGoodsPreferenceJpaEntity> =
        jpaRepository.findByMemberId(memberPk)

    override fun deleteEntitiesByMemberId(memberPk: Long) {
        jpaRepository.deleteByMemberId(memberPk)
    }

    override fun toEntity(
        preference: MemberPreference<GoodsType>,
        member: MemberJpaEntity
    ): MemberGoodsPreferenceJpaEntity =
        MemberGoodsPreferenceJpaEntity.fromDomain(preference, member)

    override fun toDomain(entity: MemberGoodsPreferenceJpaEntity): MemberPreference<GoodsType> = entity.toDomain()
}
