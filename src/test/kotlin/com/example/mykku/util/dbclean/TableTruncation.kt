package com.example.mykku.util.dbclean

class TableTruncation(private val sql: NativeSql) {

    fun truncate(tables: List<String>) {
        if (tables.isEmpty()) return
        SessionVariableOverride.foreignKeyChecksOff(sql).use {
            tables.forEach { table -> sql.update("TRUNCATE TABLE `$table`") }
        }
    }
}
