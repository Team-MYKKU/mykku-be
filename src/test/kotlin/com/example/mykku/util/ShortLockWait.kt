package com.example.mykku.util

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.SingleConnectionDataSource
import java.sql.Connection
import javax.sql.DataSource

class ShortLockWait(dataSource: DataSource) : AutoCloseable {

    private val connection: Connection = dataSource.connection

    private val originalWait: Long = connection.createStatement().use { statement ->
        statement.executeQuery(CURRENT_WAIT).use { result ->
            check(result.next()) { "세션 innodb_lock_wait_timeout을 읽지 못했습니다" }
            result.getLong(1)
        }
    }

    val jdbcTemplate = JdbcTemplate(SingleConnectionDataSource(connection, true))

    init {
        setWait(SHORT_WAIT_SECONDS)
    }

    override fun close() {
        connection.use { setWait(originalWait) }
    }

    private fun setWait(seconds: Long) {
        connection.createStatement().use { it.execute("SET SESSION innodb_lock_wait_timeout = $seconds") }
    }

    private companion object {
        const val SHORT_WAIT_SECONDS = 3L
        const val CURRENT_WAIT = "SELECT @@SESSION.innodb_lock_wait_timeout"
    }
}
