package com.example.mykku.util

import org.assertj.core.api.Assertions.assertThat
import org.springframework.jdbc.core.JdbcTemplate

class TableSnapshot private constructor(private val tables: Map<String, List<Map<String, Any?>>>) {

    fun withoutRows(rowIds: Map<String, Collection<Long>>): TableSnapshot =
        rowIds.entries.fold(this) { snapshot, (table, ids) -> snapshot.withoutRows(table, ids) }

    fun withoutRows(table: String, ids: Collection<Long>): TableSnapshot {
        val targets: Set<Any?> = ids.toSet()
        return replace(table) { rows -> rows.filterNot { it[ID] in targets } }
    }

    fun withValue(table: String, id: Long, column: String, value: Any?): TableSnapshot =
        replace(table) { rows -> rows.map { row -> if (row[ID] == id) row + (column to value) else row } }

    fun assertSameAs(expected: TableSnapshot) {
        assertThat(tables.keys).isEqualTo(expected.tables.keys)
        expected.tables.forEach { (table, rows) -> assertThat(tables.getValue(table)).`as`(table).isEqualTo(rows) }
    }

    private fun replace(table: String, change: (List<Map<String, Any?>>) -> List<Map<String, Any?>>): TableSnapshot {
        check(table in tables) { "스냅샷에 없는 테이블입니다: $table" }
        return TableSnapshot(tables + (table to sorted(change(tables.getValue(table)))))
    }

    companion object {
        private const val ID = "id"
        private const val TABLE_NAMES = "SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES " +
            "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE' AND TABLE_NAME NOT LIKE 'flyway_%' " +
            "ORDER BY TABLE_NAME"

        fun take(jdbcTemplate: JdbcTemplate): TableSnapshot {
            val names = jdbcTemplate.queryForList(TABLE_NAMES, String::class.java).filterNotNull()
            return TableSnapshot(names.associateWith { sorted(jdbcTemplate.queryForList("SELECT * FROM `$it`")) })
        }

        private fun sorted(rows: List<Map<String, Any?>>): List<Map<String, Any?>> =
            rows.map { LinkedHashMap(it) }.sortedBy { it.toString() }
    }
}
