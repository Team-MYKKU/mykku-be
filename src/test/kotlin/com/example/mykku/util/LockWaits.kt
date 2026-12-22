package com.example.mykku.util

import org.awaitility.Awaitility.await
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Duration
import java.util.concurrent.Future

class LockWaits(private val jdbcTemplate: JdbcTemplate) {

    fun requirePerformanceSchema() {
        val enabled = jdbcTemplate.queryForObject("SELECT @@performance_schema", Int::class.java)
        check(enabled == 1) { "잠금 대기를 보려면 테스트 MySQL의 performance_schema가 켜져 있어야 합니다" }
    }

    fun awaitRowLockWaits(count: Int) {
        await().atMost(TIMEOUT).until { rowLockWaits() >= count }
    }

    fun awaitRowLockWaitsOrDone(count: Int, request: Future<*>) {
        await().atMost(TIMEOUT).until { request.isDone || rowLockWaits() >= count }
    }

    fun awaitAnyLockWaitsOrDone(count: Int, request: Future<*>) {
        await().atMost(TIMEOUT).until { request.isDone || rowLockWaits() + userLockWaits() >= count }
    }

    fun rowLockWaits(): Int = jdbcTemplate.queryForObject(ROW_LOCK_WAITS, Int::class.java) ?: 0

    fun userLockWaits(): Int = jdbcTemplate.queryForObject(USER_LOCK_WAITS, Int::class.java) ?: 0

    companion object {
        const val DAILY_MESSAGE_DATE_LOCK_NAME = "CONCAT('daily_message:', ?, ':', LEFT(SHA2(DATABASE(), 256), 16))"
        private val TIMEOUT: Duration = Duration.ofSeconds(20)
        private const val ROW_LOCK_WAITS = "SELECT COUNT(*) FROM performance_schema.data_locks " +
            "WHERE OBJECT_SCHEMA = DATABASE() AND LOCK_STATUS = 'WAITING'"
        private const val USER_LOCK_WAITS = "SELECT COUNT(*) FROM performance_schema.metadata_locks " +
            "WHERE OBJECT_TYPE = 'USER LEVEL LOCK' AND LOCK_STATUS = 'PENDING' " +
            "AND OBJECT_NAME LIKE CONCAT('%:', LEFT(SHA2(DATABASE(), 256), 16))"
    }
}
