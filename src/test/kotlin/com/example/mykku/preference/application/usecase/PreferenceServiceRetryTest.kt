package com.example.mykku.preference.application.usecase

import com.example.mykku.preference.application.dto.UpdatePreferenceCommand
import com.example.mykku.preference.application.port.output.PreferenceRepository
import com.example.mykku.preference.domain.entity.MemberPreference
import com.example.mykku.preference.domain.vo.GenreType
import com.example.mykku.preference.domain.vo.PreferenceCategory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.AbstractPlatformTransactionManager
import org.springframework.transaction.support.DefaultTransactionStatus
import org.springframework.transaction.support.TransactionTemplate

@DisplayName("취향 교체 재시도 - 커밋의 낙관적 잠금 실패만 새 트랜잭션으로 다시 실행하고 처음 포함 3번에서 멈춘다 (BUG-34)")
class PreferenceServiceRetryTest {

    private val repository = CountingGenreRepository()

    @Test
    fun `두 번 커밋에 실패하고 세 번째에 성공하면 예외 없이 끝나고 교체를 세 번 실행한다`() {
        val service = serviceFailingCommits(2)

        service.updatePreferences(command())

        assertThat(repository.deletes).isEqualTo(3)
        assertThat(transactions.begins).isEqualTo(3)
    }

    @Test
    fun `세 번 모두 커밋에 실패하면 세 번 실행한 뒤 마지막 낙관적 잠금 실패를 그대로 던진다`() {
        val service = serviceFailingCommits(3)

        val thrown = assertThrows<OptimisticLockingFailureException> { service.updatePreferences(command()) }

        assertThat(thrown.message).isEqualTo("commit 3")
        assertThat(repository.deletes).isEqualTo(3)
    }

    @Test
    fun `중복 저장 같은 다른 데이터 예외는 다시 실행하지 않는다`() {
        repository.saveFailure = DataIntegrityViolationException("unique")
        val service = serviceFailingCommits(0)

        assertThrows<DataIntegrityViolationException> { service.updatePreferences(command()) }

        assertThat(repository.deletes).isEqualTo(1)
    }

    private lateinit var transactions: FailingCommits

    private fun serviceFailingCommits(failures: Int): PreferenceService {
        transactions = FailingCommits(failures)
        return PreferenceService(listOf(repository), TransactionTemplate(transactions))
    }

    private fun command() = UpdatePreferenceCommand(PreferenceCategory.GENRE, MEMBER_PK, listOf(GenreType.KPOP))

    private class FailingCommits(private val failures: Int) : AbstractPlatformTransactionManager() {

        private var commits = 0

        var begins = 0

        override fun doGetTransaction(): Any = Any()

        override fun doBegin(transaction: Any, definition: TransactionDefinition) {
            begins++
        }

        override fun doCommit(status: DefaultTransactionStatus) {
            commits++
            if (commits <= failures) throw ObjectOptimisticLockingFailureException("commit $commits", null)
        }

        override fun doRollback(status: DefaultTransactionStatus) = Unit
    }

    private class CountingGenreRepository : PreferenceRepository<GenreType> {

        var deletes = 0
        var saveFailure: RuntimeException? = null

        override val category: PreferenceCategory<GenreType> = PreferenceCategory.GENRE

        override fun saveAll(preferences: List<MemberPreference<GenreType>>): List<MemberPreference<GenreType>> {
            saveFailure?.let { throw it }
            return preferences
        }

        override fun findByMemberId(memberPk: Long): List<MemberPreference<GenreType>> = emptyList()

        override fun deleteByMemberId(memberPk: Long) {
            deletes++
        }
    }

    private companion object {
        const val MEMBER_PK = 1L
    }
}
