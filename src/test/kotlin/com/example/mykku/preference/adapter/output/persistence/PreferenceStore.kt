package com.example.mykku.preference.adapter.output.persistence

import com.example.mykku.preference.application.port.output.PreferenceRepository
import com.example.mykku.preference.domain.entity.MemberPreference
import com.example.mykku.preference.domain.vo.GenreType
import com.example.mykku.preference.domain.vo.GoodsType
import com.example.mykku.preference.domain.vo.MoodType
import com.example.mykku.preference.domain.vo.PreferenceCategory

data class StoredPreference(val id: Long, val memberId: Long, val type: Enum<*>)

class PreferenceBinding<T : Enum<T>>(val category: PreferenceCategory<T>, private val type: Class<T>) {

    val types: List<Enum<*>> = type.enumConstants.toList()

    fun saveAll(repository: PreferenceRepository<*>, rows: List<Pair<Long, Enum<*>>>): List<StoredPreference> =
        typed(repository).saveAll(rows.map { MemberPreference.create(it.first, type.cast(it.second)) }).map(::stored)

    fun findByMemberId(repository: PreferenceRepository<*>, memberId: Long): List<StoredPreference> =
        typed(repository).findByMemberId(memberId).map(::stored)

    private fun stored(preference: MemberPreference<T>) =
        StoredPreference(preference.id.value, preference.memberId, preference.type)

    @Suppress("UNCHECKED_CAST")
    private fun typed(repository: PreferenceRepository<*>): PreferenceRepository<T> {
        check(repository.category == category)
        return repository as PreferenceRepository<T>
    }
}

enum class PreferenceCategoryCase(val binding: PreferenceBinding<*>) {
    GENRE(PreferenceBinding(PreferenceCategory.GENRE, GenreType::class.java)),
    GOODS(PreferenceBinding(PreferenceCategory.GOODS, GoodsType::class.java)),
    MOOD(PreferenceBinding(PreferenceCategory.MOOD, MoodType::class.java));

    val types: List<Enum<*>>
        get() = binding.types
}

class PreferenceStore(repositories: List<PreferenceRepository<*>>) {

    private val repositoryByCategory = repositories.associateBy { it.category }

    fun saveAll(case: PreferenceCategoryCase, rows: List<Pair<Long, Enum<*>>>): List<StoredPreference> =
        case.binding.saveAll(repository(case), rows)

    fun findByMemberId(case: PreferenceCategoryCase, memberId: Long): List<StoredPreference> =
        case.binding.findByMemberId(repository(case), memberId)

    fun deleteByMemberId(case: PreferenceCategoryCase, memberId: Long) = repository(case).deleteByMemberId(memberId)

    private fun repository(case: PreferenceCategoryCase): PreferenceRepository<*> =
        repositoryByCategory.getValue(case.binding.category)
}
