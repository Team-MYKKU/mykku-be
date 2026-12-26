package com.example.mykku.achievement.adapter.output.persistence

import ch.qos.logback.classic.Level
import com.example.mykku.achievement.adapter.output.persistence.repository.ActivityOutboxJpaRepository
import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.mock
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.Clock

@DisplayName(
    "칭호 활동 아웃박스 기록 - INSERT 자체가 실패할 때만 메모리 경로로 대체하고, INSERT 뒤 생성 키(같은 커넥션의 " +
        "LAST_INSERT_ID())를 읽지 못하면 대체하지 않고 요청을 실패시킨다 (BUG-05, 교차 리뷰 #4)"
)
class ActivityOutboxGeneratedKeyTest {

    private val jpaRepository: ActivityOutboxJpaRepository = mock()

    @Test
    fun `INSERT 뒤 같은 커넥션의 LAST_INSERT_ID()로 읽은 id를 돌려준다`() {
        val jdbc = FakeJdbcTemplate(lastInsertId = { 41L })

        val id = inWritableTransaction { adapter(jdbc).appendInCurrentTransaction(EVENT) }

        assertThat(id).isEqualTo(41L)
        assertThat(jdbc.statements).containsExactly(INSERT, LAST_INSERT_ID)
    }

    @Test
    fun `INSERT 뒤 LAST_INSERT_ID()가 0이면 null 대신 IllegalStateException을 던진다`() {
        val jdbc = FakeJdbcTemplate(lastInsertId = { 0L })

        inWritableTransaction {
            assertThrows<IllegalStateException> { adapter(jdbc).appendInCurrentTransaction(EVENT) }
        }
    }

    @Test
    fun `INSERT 뒤 키 읽기가 DataAccessException이면 메모리 경로로 대체하지 않고 WARN 없이 그 예외를 던진다`() {
        val jdbc = FakeJdbcTemplate(lastInsertId = { throw DataAccessResourceFailureException("connection lost") })

        val warnings = LogCapture(ActivityOutboxRepositoryAdapter::class.java).use { logs ->
            inWritableTransaction {
                assertThrows<DataAccessResourceFailureException> { adapter(jdbc).appendInCurrentTransaction(EVENT) }
            }
            logs.messages(Level.WARN)
        }

        assertThat(warnings).isEmpty()
    }

    @Test
    fun `INSERT 자체가 실패하면 키를 읽지 않고 WARN 한 줄과 null로 메모리 경로에 맡긴다`() {
        val jdbc = FakeJdbcTemplate(insert = { throw DataIntegrityViolationException("data too long") })

        val warnings = LogCapture(ActivityOutboxRepositoryAdapter::class.java).use { logs ->
            assertThat(inWritableTransaction { adapter(jdbc).appendInCurrentTransaction(EVENT) }).isNull()
            logs.messages(Level.WARN)
        }

        assertThat(warnings).hasSize(1)
        assertThat(jdbc.statements).containsExactly(INSERT)
    }

    private fun adapter(jdbc: JdbcTemplate) = ActivityOutboxRepositoryAdapter(Clock.systemUTC(), jdbc, jpaRepository)

    private fun <T> inWritableTransaction(block: () -> T): T {
        TransactionSynchronizationManager.setActualTransactionActive(true)
        try {
            return block()
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false)
        }
    }

    private class FakeJdbcTemplate(
        private val insert: () -> Int = { 1 },
        private val lastInsertId: () -> Long? = { 1L }
    ) : JdbcTemplate() {

        val statements = mutableListOf<String>()

        override fun update(sql: String, vararg args: Any?): Int {
            statements.add(sql)
            return insert()
        }

        @Suppress("UNCHECKED_CAST")
        override fun <T : Any> queryForObject(sql: String, requiredType: Class<T>): T? {
            statements.add(sql)
            return lastInsertId() as T?
        }
    }

    private companion object {
        const val INSERT = "INSERT INTO activity_outbox (member_id, activity_type, created_at) VALUES (?, ?, ?)"
        const val LAST_INSERT_ID = "SELECT LAST_INSERT_ID()"
        val EVENT = ActivityEvent(1L, ActivityType.LIKE_PRESS)
    }
}
