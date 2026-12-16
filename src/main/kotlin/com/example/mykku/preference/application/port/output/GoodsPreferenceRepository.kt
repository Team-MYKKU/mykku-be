package com.example.mykku.preference.application.port.output

import com.example.mykku.preference.domain.entity.MemberGoodsPreference

interface GoodsPreferenceRepository {
    fun saveAll(preferences: List<MemberGoodsPreference>): List<MemberGoodsPreference>
    fun findByMemberId(memberId: Long): List<MemberGoodsPreference>
    fun deleteByMemberId(memberId: Long)
}
