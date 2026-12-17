package com.example.mykku.preference.adapter.output.persistence.repository

import com.example.mykku.preference.adapter.output.persistence.entity.MemberGoodsPreferenceJpaEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface MemberGoodsPreferenceJpaRepository : JpaRepository<MemberGoodsPreferenceJpaEntity, Long> {
    fun findByMemberId(memberId: Long): List<MemberGoodsPreferenceJpaEntity>
    fun deleteByMemberId(memberId: Long)
}
