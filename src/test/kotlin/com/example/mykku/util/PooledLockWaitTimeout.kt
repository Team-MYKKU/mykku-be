package com.example.mykku.util

import com.zaxxer.hikari.HikariDataSource
import java.sql.Connection
import javax.sql.DataSource

class PooledLockWaitTimeout(dataSource: DataSource, seconds: Int) : AutoCloseable {

    private val pool = dataSource.unwrap(HikariDataSource::class.java)

    init {
        try {
            setOnEveryPooledConnection("SET SESSION innodb_lock_wait_timeout = $seconds")
        } catch (exception: Exception) {
            close()
            throw exception
        }
    }

    override fun close() {
        pool.hikariPoolMXBean.softEvictConnections()
    }

    private fun setOnEveryPooledConnection(sql: String) {
        val borrowed = mutableListOf<Connection>()
        try {
            repeat(pool.maximumPoolSize) { borrowed.add(pool.connection) }
            borrowed.forEach { connection -> connection.createStatement().use { it.execute(sql) } }
        } finally {
            borrowed.forEach { it.close() }
        }
    }
}
