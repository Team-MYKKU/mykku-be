package com.example.mykku.util

import org.springframework.jdbc.core.ConnectionCallback
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Connection

class UncheckedRowDelete(private val jdbcTemplate: JdbcTemplate) {

    fun delete(table: String, id: Long): Int =
        checkNotNull(jdbcTemplate.execute(ConnectionCallback { deleteWithoutForeignKeyChecks(it, table, id) }))

    private fun deleteWithoutForeignKeyChecks(connection: Connection, table: String, id: Long): Int {
        setForeignKeyChecks(connection, 0)
        try {
            return connection.prepareStatement("DELETE FROM `$table` WHERE id = ?").use { statement ->
                statement.setLong(1, id)
                statement.executeUpdate()
            }
        } finally {
            setForeignKeyChecks(connection, 1)
        }
    }

    private fun setForeignKeyChecks(connection: Connection, value: Int) {
        connection.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS = $value") }
    }
}
