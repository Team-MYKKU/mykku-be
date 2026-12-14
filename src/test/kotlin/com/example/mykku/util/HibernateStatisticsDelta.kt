package com.example.mykku.util

import jakarta.persistence.EntityManagerFactory
import org.hibernate.SessionFactory
import org.hibernate.stat.Statistics

class HibernateStatisticsDelta(entityManagerFactory: EntityManagerFactory) {

    private val statistics: Statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics

    fun statements(action: () -> Unit): Long = measure(action).statements

    // 세션이 JDBC 커넥션을 얻은 횟수다. SQL 없이 트랜잭션만 열어도 1이 된다
    fun connections(action: () -> Unit): Long = measure(action).connections

    fun work(action: () -> Unit): Work =
        measure(action).let { Work(it.statements, it.entityLoads, it.rows.values.sum()) }

    fun queryExecutions(matching: (String) -> Boolean, action: () -> Unit): Long =
        measure(action).executions.filterKeys(matching).values.sum()

    private fun measure(action: () -> Unit): Snapshot {
        val wasEnabled = statistics.isStatisticsEnabled
        statistics.isStatisticsEnabled = true
        try {
            val before = snapshot()
            action()
            return snapshot() - before
        } finally {
            statistics.isStatisticsEnabled = wasEnabled
        }
    }

    private fun snapshot(): Snapshot {
        val queries = statistics.queries.associateWith { statistics.getQueryStatistics(it) }
        return Snapshot(
            statements = statistics.prepareStatementCount,
            connections = statistics.connectCount,
            entityLoads = statistics.entityLoadCount,
            executions = queries.mapValues { it.value.executionCount },
            rows = queries.mapValues { it.value.executionRowCount }
        )
    }

    data class Work(val statements: Long, val entityLoads: Long, val rowsReturned: Long)

    private data class Snapshot(
        val statements: Long,
        val connections: Long,
        val entityLoads: Long,
        val executions: Map<String, Long>,
        val rows: Map<String, Long>
    ) {

        operator fun minus(before: Snapshot): Snapshot = Snapshot(
            statements - before.statements,
            connections - before.connections,
            entityLoads - before.entityLoads,
            delta(executions, before.executions),
            delta(rows, before.rows)
        )

        private fun delta(after: Map<String, Long>, before: Map<String, Long>): Map<String, Long> =
            after.mapValues { (query, count) -> count - (before[query] ?: 0L) }
    }
}
