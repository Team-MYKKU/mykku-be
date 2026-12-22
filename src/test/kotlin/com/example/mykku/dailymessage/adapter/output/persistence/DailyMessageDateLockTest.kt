package com.example.mykku.dailymessage.adapter.output.persistence

import com.example.mykku.BaseControllerTest
import com.example.mykku.dailymessage.application.port.output.DailyMessageRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.CannotAcquireLockException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.SingleConnectionDataSource
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate
import javax.sql.DataSource

@DisplayName("하루덕담 날짜 잠금 - 트랜잭션의 연결로 날짜 이름 잠금을 잡아 커밋·롤백 뒤에 풀고, 대기가 innodb_lock_wait_timeout을 넘으면 C301로 가는 예외다 (BUG-15)")
class DailyMessageDateLockTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageRepository: DailyMessageRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    @Test
    fun `잡은 잠금은 트랜잭션의 연결이 쥐고 커밋 뒤에 푼다`() {
        val heldByTransaction = transactionTemplate.execute {
            dailyMessageRepository.lockDate(DATE)
            jdbcTemplate.queryForObject("SELECT IS_USED_LOCK($LOCK_NAME) = CONNECTION_ID()", Int::class.java, "$DATE")
        }

        assertThat(heldByTransaction).isEqualTo(1)
        assertThat(lockHolder(DATE)).isNull()
    }

    @Test
    fun `트랜잭션이 롤백돼도 잠금을 푼다`() {
        assertThrows<IllegalStateException> {
            transactionTemplate.executeWithoutResult {
                dailyMessageRepository.lockDate(DATE)
                throw IllegalStateException("롤백")
            }
        }

        assertThat(lockHolder(DATE)).isNull()
    }

    @Test
    fun `트랜잭션 밖에서는 잠그지 않고 IllegalStateException이다`() {
        assertThrows<IllegalStateException> { dailyMessageRepository.lockDate(DATE) }

        assertThat(lockHolder(DATE)).isNull()
    }

    @Test
    fun `다른 날짜 잠금은 서로 기다리지 않는다`() {
        holdLockOnOwnConnection(DATE.plusDays(1)) {
            transactionTemplate.executeWithoutResult { dailyMessageRepository.lockDate(DATE) }
        }

        assertThat(lockHolder(DATE)).isNull()
    }

    @Test
    fun `다른 연결이 같은 날짜를 쥐고 있으면 innodb_lock_wait_timeout만큼 기다린 뒤 CannotAcquireLockException이다`() {
        holdLockOnOwnConnection(DATE) {
            transactionTemplate.executeWithoutResult { assertLockWaitTimesOut() }
        }

        assertThat(lockHolder(DATE)).isNull()
    }

    private fun assertLockWaitTimesOut() {
        jdbcTemplate.execute("SET SESSION innodb_lock_wait_timeout = 1")
        try {
            assertThrows<CannotAcquireLockException> { dailyMessageRepository.lockDate(DATE) }
        } finally {
            jdbcTemplate.execute("SET SESSION innodb_lock_wait_timeout = DEFAULT")
        }
    }

    private fun holdLockOnOwnConnection(date: LocalDate, action: () -> Unit) {
        dataSource.connection.use { connection ->
            val own = JdbcTemplate(SingleConnectionDataSource(connection, true))
            assertThat(own.queryForObject("SELECT GET_LOCK($LOCK_NAME, 0)", Int::class.java, "$date")).isEqualTo(1)
            try {
                action()
            } finally {
                own.queryForObject("SELECT RELEASE_LOCK($LOCK_NAME)", Int::class.java, "$date")
            }
        }
    }

    private fun lockHolder(date: LocalDate): Long? =
        jdbcTemplate.queryForObject("SELECT IS_USED_LOCK($LOCK_NAME)", Long::class.java, "$date")

    private companion object {
        const val LOCK_NAME = "CONCAT('daily_message:', ?, ':', LEFT(SHA2(DATABASE(), 256), 16))"
        val DATE: LocalDate = LocalDate.of(2026, 12, 25)
    }
}
