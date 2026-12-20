package com.example.mykku.preference.application.port.output

import com.example.mykku.preference.domain.entity.MemberPreference
import com.example.mykku.preference.domain.vo.PreferenceCategory

interface PreferenceRepository<T : Enum<T>> {
    val category: PreferenceCategory<T>
    fun saveAll(preferences: List<MemberPreference<T>>): List<MemberPreference<T>>
    fun findByMemberId(memberPk: Long): List<MemberPreference<T>>
    fun deleteByMemberId(memberPk: Long)
}
