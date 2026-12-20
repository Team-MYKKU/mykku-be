package com.example.mykku.util

import org.awaitility.Awaitility.await
import org.springframework.jdbc.core.ArgumentPreparedStatementSetter
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Connection
import java.sql.Statement
import java.time.Duration
import javax.sql.DataSource

class RowLockBlocker(dataSource: DataSource, private val jdbcTemplate: JdbcTemplate) : AutoCloseable {

    private val connection: Connection = dataSource.connection.apply { autoCommit = false }

    fun lock(table: String, id: Long) {
        execute("SELECT id FROM `$table` WHERE id = ? FOR UPDATE", id)
    }

    fun deleteAndCommit(table: String, id: Long) {
        execute("DELETE FROM `$table` WHERE id = ?", id)
        connection.commit()
    }

    fun execute(sql: String, vararg args: Any?) {
        connection.prepareStatement(sql).use { statement ->
            ArgumentPreparedStatementSetter(args).setValues(statement)
            statement.execute()
        }
    }

    fun insert(sql: String, vararg args: Any?): Long =
        connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { statement ->
            ArgumentPreparedStatementSetter(args).setValues(statement)
            statement.executeUpdate()
            statement.generatedKeys.use { keys ->
                check(keys.next()) { "INSERT가 만든 키가 없습니다: $sql" }
                keys.getLong(1)
            }
        }

    fun awaitWaiting(table: String, count: Int = 1) {
        await().atMost(TIMEOUT).until { waiting(table) >= count }
    }

    fun commit() {
        connection.commit()
    }

    override fun close() {
        connection.rollback()
        connection.close()
    }

    private fun waiting(table: String): Int = jdbcTemplate.queryForObject(WAITING, Int::class.java, table) ?: 0

    private companion object {
        val TIMEOUT: Duration = Duration.ofSeconds(20)
        const val WAITING = "SELECT COUNT(*) FROM performance_schema.data_locks " +
            "WHERE OBJECT_SCHEMA = DATABASE() AND OBJECT_NAME = ? AND LOCK_STATUS = 'WAITING'"
    }
}
