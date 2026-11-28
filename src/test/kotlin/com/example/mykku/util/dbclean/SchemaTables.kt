package com.example.mykku.util.dbclean

import java.util.concurrent.ConcurrentHashMap

class SchemaTables(val schema: String, val names: List<String>) {

    companion object {
        private val tablesBySchema = ConcurrentHashMap<String, SchemaTables>()
        private const val CURRENT_SCHEMA = "SELECT DATABASE()"
        private const val TABLE_NAMES = "SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES " +
            "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE' AND TABLE_NAME NOT LIKE 'flyway_%'"

        fun current(sql: NativeSql): SchemaTables =
            tablesBySchema.computeIfAbsent(sql.text(CURRENT_SCHEMA)) { SchemaTables(it, sql.texts(TABLE_NAMES)) }
    }
}
