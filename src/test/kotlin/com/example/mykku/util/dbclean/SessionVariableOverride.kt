package com.example.mykku.util.dbclean

class SessionVariableOverride private constructor(
    private val sql: NativeSql,
    private val restore: String
) : AutoCloseable {

    override fun close() {
        sql.update(restore)
    }

    companion object {
        fun foreignKeyChecksOff(sql: NativeSql): SessionVariableOverride {
            sql.update("SET FOREIGN_KEY_CHECKS = 0")
            return SessionVariableOverride(sql, "SET FOREIGN_KEY_CHECKS = 1")
        }

        fun freshStatistics(sql: NativeSql): SessionVariableOverride {
            val previous = sql.text("SELECT @@SESSION.information_schema_stats_expiry").toLong()
            sql.update("SET SESSION information_schema_stats_expiry = 0")
            return SessionVariableOverride(sql, "SET SESSION information_schema_stats_expiry = $previous")
        }
    }
}
