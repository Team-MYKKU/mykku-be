package com.example.mykku.achievement.adapter.output.persistence

import com.example.mykku.achievement.adapter.output.persistence.entity.ActivityOutboxJpaEntity
import com.example.mykku.achievement.adapter.output.persistence.repository.ActivityOutboxJpaRepository
import com.example.mykku.achievement.application.dto.RecordedActivity
import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityOutboxRepository
import org.slf4j.LoggerFactory
import org.springframework.dao.DataAccessException
import org.springframework.dao.PessimisticLockingFailureException
import org.springframework.data.domain.PageRequest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.Clock
import java.time.LocalDateTime

@Repository
class ActivityOutboxRepositoryAdapter(
    private val clock: Clock,
    private val jdbcTemplate: JdbcTemplate,
    private val jpaRepository: ActivityOutboxJpaRepository
) : ActivityOutboxRepository {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun appendInCurrentTransaction(event: ActivityEvent): Long? {
        if (!inWritableTransaction()) return null
        if (!inserted(event)) return null
        return insertedId()
    }

    override fun deleteRetryable(id: Long, maxAttempts: Int): Boolean =
        jpaRepository.deleteRetryableById(id, maxAttempts) == 1

    override fun findPendingBefore(
        activity: RecordedActivity,
        afterId: Long,
        maxAttempts: Int,
        limit: Int
    ): List<RecordedActivity> =
        jpaRepository.findPendingBetween(activity.memberPk, afterId, activity.id, maxAttempts, PageRequest.of(0, limit))
            .map(ActivityOutboxJpaEntity::toRecordedActivity)

    override fun findRetryable(
        createdBefore: LocalDateTime,
        maxAttempts: Int,
        afterId: Long,
        excludedMemberPks: Set<Long>,
        limit: Int
    ): List<RecordedActivity> {
        val page = PageRequest.of(0, limit)
        val rows = if (excludedMemberPks.isEmpty()) {
            jpaRepository.findRetryable(createdBefore, maxAttempts, afterId, page)
        } else {
            jpaRepository.findRetryableExcluding(createdBefore, maxAttempts, afterId, excludedMemberPks, page)
        }
        return rows.map(ActivityOutboxJpaEntity::toRecordedActivity)
    }

    override fun increaseAttempts(id: Long, maxAttempts: Int): Int? {
        if (jpaRepository.increaseAttempts(id, maxAttempts) == 0) return null
        return jpaRepository.findAttemptsById(id)
    }

    private fun inWritableTransaction(): Boolean =
        TransactionSynchronizationManager.isActualTransactionActive() &&
            !TransactionSynchronizationManager.isCurrentTransactionReadOnly()

    private fun inserted(event: ActivityEvent): Boolean = try {
        jdbcTemplate.update(INSERT, event.memberPk, event.activityType.name, LocalDateTime.now(clock))
        true
    } catch (failure: DataAccessException) {
        if (failure is PessimisticLockingFailureException) throw failure
        log.warn(APPEND_FAILED, event.memberPk, event.activityType, failure)
        false
    }

    private fun insertedId(): Long {
        val id = jdbcTemplate.queryForObject(LAST_INSERT_ID, Long::class.java)
        check(id != null && id > 0) { KEY_MISSING }
        return id
    }

    private companion object {
        const val INSERT = "INSERT INTO activity_outbox (member_id, activity_type, created_at) VALUES (?, ?, ?)"
        const val LAST_INSERT_ID = "SELECT LAST_INSERT_ID()"
        const val KEY_MISSING = "activity_outbox INSERT가 성공했는데 생성된 id가 없습니다"
        const val APPEND_FAILED = "칭호 활동 아웃박스 기록에 실패해 커밋 뒤 메모리 작업으로만 처리합니다: " +
            "memberId={}, activityType={}"
    }
}
