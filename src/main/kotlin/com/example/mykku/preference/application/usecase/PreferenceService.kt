package com.example.mykku.preference.application.usecase

import com.example.mykku.preference.application.dto.PreferenceResult
import com.example.mykku.preference.application.dto.UpdatePreferenceCommand
import com.example.mykku.preference.application.port.input.GetPreferenceUseCase
import com.example.mykku.preference.application.port.input.UpdatePreferenceUseCase
import com.example.mykku.preference.application.port.output.PreferenceRepository
import com.example.mykku.preference.domain.entity.MemberPreference
import com.example.mykku.preference.domain.vo.PreferenceCategory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class PreferenceService(
    repositories: List<PreferenceRepository<*>>
) : GetPreferenceUseCase, UpdatePreferenceUseCase {

    private val repositoryByCategory: Map<PreferenceCategory<*>, PreferenceRepository<*>> =
        repositories.associateBy { it.category }

    @Transactional(readOnly = true)
    override fun <T : Enum<T>> getPreferences(category: PreferenceCategory<T>, memberId: Long): PreferenceResult<T> {
        val preferences = repositoryOf(category).findByMemberId(memberId)
        return PreferenceResult(types = preferences.map { it.type })
    }

    @Transactional
    override fun <T : Enum<T>> updatePreferences(command: UpdatePreferenceCommand<T>) {
        val repository = repositoryOf(command.category)
        repository.deleteByMemberId(command.memberId)
        repository.saveAll(command.types.map { MemberPreference.create(command.memberId, it) })
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Enum<T>> repositoryOf(category: PreferenceCategory<T>): PreferenceRepository<T> =
        checkNotNull(repositoryByCategory[category]) { "Preference repository not found: $category" }
            as PreferenceRepository<T>
}
