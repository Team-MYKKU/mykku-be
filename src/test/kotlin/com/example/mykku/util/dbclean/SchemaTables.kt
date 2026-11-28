package com.example.mykku.util.dbclean

import java.util.concurrent.ConcurrentHashMap

class SchemaTables(val schema: String, val names: List<String>, autoIncrementTables: Collection<String>) {

    val withoutAutoIncrement: Set<String> = names.toSet() - autoIncrementTables.toSet()

    val rowsPresentQuery: String = unionOf { "SELECT '$it' FROM DUAL WHERE EXISTS (SELECT 1 FROM `$it`)" }

    val rowCountsQuery: String = unionOf { "SELECT '$it', COUNT(*) FROM `$it`" }

    private fun unionOf(select: (String) -> String): String = names.joinToString(" UNION ALL ", transform = select)

    companion object {
        private val tablesBySchema = ConcurrentHashMap<String, SchemaTables>()
        private const val CURRENT_SCHEMA = "SELECT DATABASE()"
        private const val TABLE_NAMES = "SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES " +
            "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE' AND TABLE_NAME NOT LIKE 'flyway_%'"
        private const val AUTO_INCREMENT_TABLES = "SELECT TABLE_NAME FROM INFORMATION_SCHEMA.COLUMNS " +
            "WHERE TABLE_SCHEMA = DATABASE() AND EXTRA LIKE '%auto_increment%'"

        fun current(sql: NativeSql): SchemaTables =
            tablesBySchema.computeIfAbsent(sql.text(CURRENT_SCHEMA)) { read(sql, it) }

        fun read(sql: NativeSql): SchemaTables = read(sql, sql.text(CURRENT_SCHEMA))

        private fun read(sql: NativeSql, schema: String): SchemaTables =
            SchemaTables(schema, sql.texts(TABLE_NAMES), sql.texts(AUTO_INCREMENT_TABLES))
    }
}
