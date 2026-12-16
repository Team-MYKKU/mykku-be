package com.example.mykku.preference.application.port.output

import com.example.mykku.preference.domain.entity.MemberMoodPreference

interface MoodPreferenceRepository {
    fun saveAll(preferences: List<MemberMoodPreference>): List<MemberMoodPreference>
    fun findByMemberId(memberId: Long): List<MemberMoodPreference>
    fun deleteByMemberId(memberId: Long)
}
