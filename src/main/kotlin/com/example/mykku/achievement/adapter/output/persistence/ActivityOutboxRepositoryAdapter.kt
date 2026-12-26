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
import org.springframework.jdbc.support.GeneratedKeyHolder
import org.springframework.jdbc.support.KeyHolder
import org.springframework.stereotype.Repository
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.Statement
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
        val keyHolder = GeneratedKeyHolder()
        if (!inserted(event, keyHolder)) return null
        return checkNotNull(keyHolder.key) { KEY_MISSING }.toLong()
    }

    override fun deleteRetryable(id: Long, maxAttempts: Int): Boolean =
        jpaRepository.deleteRetryableById(id, maxAttempts) == 1

    override fun findPendingBefore(activity: RecordedActivity, maxAttempts: Int): List<RecordedActivity> =
        jpaRepository.findPendingBefore(activity.memberPk, activity.id, maxAttempts)
            .map(ActivityOutboxJpaEntity::toRecordedActivity)

    override fun findRetryable(createdBefore: LocalDateTime, maxAttempts: Int, limit: Int): List<RecordedActivity> =
        jpaRepository.findRetryable(createdBefore, maxAttempts, PageRequest.of(0, limit))
            .map(ActivityOutboxJpaEntity::toRecordedActivity)

    override fun increaseAttempts(id: Long, maxAttempts: Int): Int? {
        if (jpaRepository.increaseAttempts(id, maxAttempts) == 0) return null
        return jpaRepository.findAttemptsById(id)
    }

    private fun inWritableTransaction(): Boolean =
        TransactionSynchronizationManager.isActualTransactionActive() &&
            !TransactionSynchronizationManager.isCurrentTransactionReadOnly()

    private fun inserted(event: ActivityEvent, keyHolder: KeyHolder): Boolean = try {
        jdbcTemplate.update({ connection -> insertStatement(connection, event) }, keyHolder)
        true
    } catch (failure: DataAccessException) {
        if (failure is PessimisticLockingFailureException) throw failure
        log.warn(APPEND_FAILED, event.memberPk, event.activityType, failure)
        false
    }

    private fun insertStatement(connection: Connection, event: ActivityEvent): PreparedStatement =
        connection.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS).apply {
            setLong(1, event.memberPk)
            setString(2, event.activityType.name)
            setObject(3, LocalDateTime.now(clock))
        }

    private companion object {
        const val INSERT = "INSERT INTO activity_outbox (member_id, activity_type, created_at) VALUES (?, ?, ?)"
        const val KEY_MISSING = "activity_outbox INSERT가 성공했는데 생성된 id가 없습니다"
        const val APPEND_FAILED = "칭호 활동 아웃박스 기록에 실패해 커밋 뒤 메모리 작업으로만 처리합니다: " +
            "memberId={}, activityType={}"
    }
}
