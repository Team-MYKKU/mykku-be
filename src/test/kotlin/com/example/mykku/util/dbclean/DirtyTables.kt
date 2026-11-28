package com.example.mykku.util.dbclean

class DirtyTables(private val sql: NativeSql, private val tables: SchemaTables) {

    fun since(writesAtLastCleanup: Map<String, Long>?, writes: Map<String, Long>): List<String> {
        if (writesAtLastCleanup == null || tables.names.isEmpty()) return tables.names
        val dirty = rowsPresent() + countersAdvanced() + tables.withoutAutoIncrement +
            TableWriteCounts.unrecorded(tables.names, writes) +
            TableWriteCounts.changed(tables.names, writesAtLastCleanup, writes)
        return tables.names.filter { it in dirty }
    }

    private fun rowsPresent(): Set<String> = sql.texts(tables.rowsPresentQuery).toSet()

    private fun countersAdvanced(): Set<String> =
        SessionVariableOverride.freshStatistics(sql).use { sql.texts(ADVANCED_COUNTERS).toSet() }

    private companion object {
        const val ADVANCED_COUNTERS = "SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES " +
            "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE' AND AUTO_INCREMENT > 1"
    }
}
