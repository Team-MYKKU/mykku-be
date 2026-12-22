package com.example.mykku.util

import com.zaxxer.hikari.HikariDataSource
import javax.sql.DataSource

class PooledLockWaitTimeout(dataSource: DataSource, seconds: Int) : AutoCloseable {

    private val pool = dataSource.unwrap(HikariDataSource::class.java)

    init {
        val borrowed = List(pool.maximumPoolSize) { pool.connection }
        try {
            borrowed.forEach { connection ->
                connection.createStatement().use { it.execute("SET SESSION innodb_lock_wait_timeout = $seconds") }
            }
        } finally {
            borrowed.forEach { it.close() }
        }
    }

    override fun close() {
        pool.hikariPoolMXBean.softEvictConnections()
    }
}
