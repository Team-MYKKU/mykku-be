package com.example.mykku.preference.adapter.output.persistence

import com.example.mykku.preference.application.port.output.GenrePreferenceRepository
import com.example.mykku.preference.application.port.output.GoodsPreferenceRepository
import com.example.mykku.preference.application.port.output.MoodPreferenceRepository
import com.example.mykku.preference.domain.entity.MemberGenrePreference
import com.example.mykku.preference.domain.entity.MemberGoodsPreference
import com.example.mykku.preference.domain.entity.MemberMoodPreference
import com.example.mykku.preference.domain.vo.GenreType
import com.example.mykku.preference.domain.vo.GoodsType
import com.example.mykku.preference.domain.vo.MoodType

data class StoredPreference(val id: Long, val memberId: Long, val type: Enum<*>)

enum class PreferenceCategoryCase(val types: List<Enum<*>>) {
    GENRE(GenreType.entries),
    GOODS(GoodsType.entries),
    MOOD(MoodType.entries)
}

class PreferenceStore(
    private val genre: GenrePreferenceRepository,
    private val goods: GoodsPreferenceRepository,
    private val mood: MoodPreferenceRepository
) {
    fun saveAll(case: PreferenceCategoryCase, rows: List<Pair<Long, Enum<*>>>): List<StoredPreference> = when (case) {
        PreferenceCategoryCase.GENRE ->
            genre.saveAll(rows.map { MemberGenrePreference.create(it.first, it.second as GenreType) })
                .map { StoredPreference(it.id.value, it.memberId, it.genreType) }
        PreferenceCategoryCase.GOODS ->
            goods.saveAll(rows.map { MemberGoodsPreference.create(it.first, it.second as GoodsType) })
                .map { StoredPreference(it.id.value, it.memberId, it.goodsType) }
        PreferenceCategoryCase.MOOD ->
            mood.saveAll(rows.map { MemberMoodPreference.create(it.first, it.second as MoodType) })
                .map { StoredPreference(it.id.value, it.memberId, it.moodType) }
    }

    fun findByMemberId(case: PreferenceCategoryCase, memberId: Long): List<StoredPreference> = when (case) {
        PreferenceCategoryCase.GENRE ->
            genre.findByMemberId(memberId).map { StoredPreference(it.id.value, it.memberId, it.genreType) }
        PreferenceCategoryCase.GOODS ->
            goods.findByMemberId(memberId).map { StoredPreference(it.id.value, it.memberId, it.goodsType) }
        PreferenceCategoryCase.MOOD ->
            mood.findByMemberId(memberId).map { StoredPreference(it.id.value, it.memberId, it.moodType) }
    }

    fun deleteByMemberId(case: PreferenceCategoryCase, memberId: Long) = when (case) {
        PreferenceCategoryCase.GENRE -> genre.deleteByMemberId(memberId)
        PreferenceCategoryCase.GOODS -> goods.deleteByMemberId(memberId)
        PreferenceCategoryCase.MOOD -> mood.deleteByMemberId(memberId)
    }
}
