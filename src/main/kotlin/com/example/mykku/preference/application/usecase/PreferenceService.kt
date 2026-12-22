package com.example.mykku.preference.application.usecase

import com.example.mykku.preference.application.dto.PreferenceResult
import com.example.mykku.preference.application.dto.UpdatePreferenceCommand
import com.example.mykku.preference.application.port.input.GetPreferenceUseCase
import com.example.mykku.preference.application.port.input.UpdatePreferenceUseCase
import com.example.mykku.preference.application.port.output.PreferenceRepository
import com.example.mykku.preference.domain.entity.MemberPreference
import com.example.mykku.preference.domain.vo.PreferenceCategory
import org.slf4j.LoggerFactory
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate

@Service
class PreferenceService(
    repositories: List<PreferenceRepository<*>>,
    private val transactionTemplate: TransactionTemplate
) : GetPreferenceUseCase, UpdatePreferenceUseCase {

    private val repositoryByCategory: Map<PreferenceCategory<*>, PreferenceRepository<*>> =
        repositories.associateBy { it.category }

    @Transactional(readOnly = true)
    override fun <T : Enum<T>> getPreferences(category: PreferenceCategory<T>, memberPk: Long): PreferenceResult<T> {
        val preferences = repositoryOf(category).findByMemberId(memberPk)
        return PreferenceResult(types = preferences.map { it.type })
    }

    override fun <T : Enum<T>> updatePreferences(command: UpdatePreferenceCommand<T>) {
        repeat(MAX_ATTEMPTS - 1) { attempt ->
            if (replaceOrConflict(command, attempt + 1)) return
        }
        transactionTemplate.executeWithoutResult { replace(command) }
    }

    private fun <T : Enum<T>> replaceOrConflict(command: UpdatePreferenceCommand<T>, attempt: Int): Boolean =
        try {
            transactionTemplate.executeWithoutResult { replace(command) }
            true
        } catch (exception: OptimisticLockingFailureException) {
            log.info(REPLACE_CONFLICT, command.category, command.memberPk, attempt, exception.javaClass.simpleName)
            false
        }

    private fun <T : Enum<T>> replace(command: UpdatePreferenceCommand<T>) {
        val repository = repositoryOf(command.category)
        repository.deleteByMemberId(command.memberPk)
        repository.saveAll(command.types.map { MemberPreference.create(command.memberPk, it) })
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Enum<T>> repositoryOf(category: PreferenceCategory<T>): PreferenceRepository<T> =
        checkNotNull(repositoryByCategory[category]) { "Preference repository not found: $category" }
            as PreferenceRepository<T>

    companion object {
        const val MAX_ATTEMPTS = 3
        const val REPLACE_CONFLICT = "취향 교체가 겹친 교체와 충돌해 새 트랜잭션으로 다시 실행합니다: " +
            "category={}, memberPk={}, attempt={}, cause={}"
        private val log = LoggerFactory.getLogger(PreferenceService::class.java)
    }
}
