package com.example.mykku.preference.adapter.output.persistence.repository

import com.example.mykku.preference.adapter.output.persistence.entity.MemberMoodPreferenceJpaEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface MemberMoodPreferenceJpaRepository : JpaRepository<MemberMoodPreferenceJpaEntity, Long> {
    fun findByMemberId(memberId: Long): List<MemberMoodPreferenceJpaEntity>
    fun deleteByMemberId(memberId: Long)
}
