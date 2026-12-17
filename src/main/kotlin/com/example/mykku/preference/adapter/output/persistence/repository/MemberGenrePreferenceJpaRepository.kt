package com.example.mykku.preference.adapter.output.persistence.repository

import com.example.mykku.preference.adapter.output.persistence.entity.MemberGenrePreferenceJpaEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface MemberGenrePreferenceJpaRepository : JpaRepository<MemberGenrePreferenceJpaEntity, Long> {
    fun findByMemberId(memberId: Long): List<MemberGenrePreferenceJpaEntity>
    fun deleteByMemberId(memberId: Long)
}
