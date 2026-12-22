package com.example.mykku.dailymessage.adapter.output.persistence

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.application.port.output.DailyMessageRepository
import com.example.mykku.dailymessage.domain.entity.DailyMessage
import com.example.mykku.dailymessage.domain.vo.DailyMessageId
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.slf4j.LoggerFactory
import org.springframework.dao.CannotAcquireLockException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime

@Component
class DailyMessageRepositoryAdapter(
    private val dailyMessageJpaRepository: DailyMessageJpaRepository,
    private val clock: Clock
) : DailyMessageRepository {

    override fun save(dailyMessage: DailyMessage): DailyMessage {
        if (dailyMessage.id.value == 0L) {
            return dailyMessageJpaRepository.save(DailyMessageJpaEntity.fromDomain(dailyMessage)).toDomain()
        }
        val jpaEntity = dailyMessageJpaRepository.findByIdOrNull(dailyMessage.id.value)
            ?: throw IllegalStateException("수정할 덕담 행이 없습니다: ${dailyMessage.id.value}")
        jpaEntity.updateFromDomain(dailyMessage)
        return dailyMessageJpaRepository.save(jpaEntity).toDomain()
    }

    override fun findById(id: DailyMessageId): DailyMessage? {
        return dailyMessageJpaRepository.findById(id.value)
            .map { it.toDomain() }
            .orElse(null)
    }

    override fun findByDateBeforeOrEqual(date: LocalDate, scope: ViewerScope, pageable: Pageable): Page<DailyMessage> {
        val page = dailyMessageJpaRepository.findByDateBeforeOrEqual(date, pageable)
        if (hasNothingHiddenFrom(scope, page)) return page.map { it.toDomain() }
        return dailyMessageJpaRepository.findByDateBeforeOrEqualAndVisibilityIn(date, scope.visibilities, pageable)
            .map { it.toDomain() }
    }

    private fun hasNothingHiddenFrom(scope: ViewerScope, page: Page<DailyMessageJpaEntity>): Boolean =
        page.content.all { scope.canSee(it.visibility) } &&
            !dailyMessageJpaRepository.existsByVisibilityNotIn(scope.visibilities)

    override fun findAll(pageable: Pageable): Page<DailyMessage> {
        return dailyMessageJpaRepository.findAll(pageable)
            .map { it.toDomain() }
    }

    override fun deleteById(id: DailyMessageId) {
        dailyMessageJpaRepository.deleteById(id.value)
    }

    override fun findAllByDate(date: LocalDate): List<DailyMessage> {
        return dailyMessageJpaRepository.findAllByDate(date).map { it.toDomain() }
    }

    override fun updateVisibility(id: DailyMessageId, visibility: ContentVisibility): Boolean {
        return dailyMessageJpaRepository.updateVisibility(id.value, visibility.name, LocalDateTime.now(clock)) == 1
    }

    override fun lockDate(date: LocalDate) {
        check(isInTransaction()) { "덕담 날짜 잠금은 트랜잭션 안에서만 잡는다" }
        val name = date.toString()
        val acquired = dailyMessageJpaRepository.acquireDateLock(name)
        if (acquired != LOCK_ACQUIRED) {
            throw CannotAcquireLockException("덕담 날짜 잠금을 얻지 못했습니다: date=$name, result=$acquired")
        }
        TransactionSynchronizationManager.registerSynchronization(DateLockRelease(name))
    }

    private fun isInTransaction(): Boolean =
        TransactionSynchronizationManager.isSynchronizationActive() &&
            TransactionSynchronizationManager.isActualTransactionActive()

    private inner class DateLockRelease(private val date: String) : TransactionSynchronization {

        override fun afterCompletion(status: Int) {
            val released = dailyMessageJpaRepository.releaseDateLock(date)
            if (released != LOCK_RELEASED) {
                log.warn("덕담 날짜 잠금을 풀지 못했습니다: date={}, result={}", date, released)
            }
        }
    }

    private companion object {
        val log = LoggerFactory.getLogger(DailyMessageRepositoryAdapter::class.java)
        const val LOCK_ACQUIRED = 1L
        const val LOCK_RELEASED = 1L
    }
}
