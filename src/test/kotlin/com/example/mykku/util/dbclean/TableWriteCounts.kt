package com.example.mykku.util.dbclean

import java.util.concurrent.ConcurrentHashMap

object TableWriteCounts {

    private val countsAtLastCleanup = ConcurrentHashMap<String, Map<String, Long>>()
    private const val QUERY = "SELECT OBJECT_NAME, COUNT_WRITE " +
        "FROM performance_schema.table_io_waits_summary_by_table " +
        "WHERE OBJECT_TYPE = 'TABLE' AND OBJECT_SCHEMA = DATABASE()"

    fun read(sql: NativeSql): Map<String, Long> = sql.counts(QUERY)

    fun atLastCleanup(schema: String): Map<String, Long>? = countsAtLastCleanup[schema]

    fun remember(schema: String, counts: Map<String, Long>) {
        countsAtLastCleanup[schema] = counts
    }

    fun changed(tables: List<String>, before: Map<String, Long>, after: Map<String, Long>): List<String> =
        tables.filter { (before[it] ?: 0L) != (after[it] ?: 0L) }

    fun unrecorded(tables: List<String>, counts: Map<String, Long>): List<String> = tables.filterNot { it in counts }
}
