package com.example.mykku.util

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.SingleConnectionDataSource
import java.sql.Connection
import javax.sql.DataSource

class ShortLockWait(dataSource: DataSource) : AutoCloseable {

    private val connection: Connection = dataSource.connection.also { execute(it, SHORT_WAIT) }

    val jdbcTemplate = JdbcTemplate(SingleConnectionDataSource(connection, true))

    override fun close() {
        connection.use { execute(it, DEFAULT_WAIT) }
    }

    private companion object {
        const val SHORT_WAIT = "SET SESSION innodb_lock_wait_timeout = 3"
        const val DEFAULT_WAIT = "SET SESSION innodb_lock_wait_timeout = DEFAULT"

        fun execute(connection: Connection, sql: String) {
            connection.createStatement().use { it.execute(sql) }
        }
    }
}
