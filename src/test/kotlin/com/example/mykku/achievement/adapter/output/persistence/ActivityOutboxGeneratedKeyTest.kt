package com.example.mykku.achievement.adapter.output.persistence

import com.example.mykku.achievement.adapter.output.persistence.repository.ActivityOutboxJpaRepository
import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.domain.vo.ActivityType
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.PreparedStatementCreator
import org.springframework.jdbc.support.KeyHolder
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.Clock

@DisplayName("칭호 활동 아웃박스 기록 - INSERT가 됐는데 생성 키가 없으면 메모리 경로로 대체하지 않고 요청을 실패시킨다 (BUG-05)")
class ActivityOutboxGeneratedKeyTest {

    private val jdbcTemplate: JdbcTemplate = mock()

    private val jpaRepository: ActivityOutboxJpaRepository = mock()

    private val adapter = ActivityOutboxRepositoryAdapter(Clock.systemUTC(), jdbcTemplate, jpaRepository)

    @Test
    fun `쓰기 트랜잭션에서 INSERT가 생성 키 없이 끝나면 null 대신 IllegalStateException을 던진다`() {
        whenever(jdbcTemplate.update(any<PreparedStatementCreator>(), any<KeyHolder>())).thenReturn(1)

        inWritableTransaction {
            assertThrows<IllegalStateException> { adapter.appendInCurrentTransaction(EVENT) }
        }

        verify(jdbcTemplate).update(any<PreparedStatementCreator>(), any<KeyHolder>())
    }

    private fun <T> inWritableTransaction(block: () -> T): T {
        TransactionSynchronizationManager.setActualTransactionActive(true)
        try {
            return block()
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false)
        }
    }

    private companion object {
        val EVENT = ActivityEvent(1L, ActivityType.LIKE_PRESS)
    }
}
