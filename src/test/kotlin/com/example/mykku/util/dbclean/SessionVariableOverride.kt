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
    }
}
