package com.example.mykku.util.dbclean

class SchemaCleanup(private val sql: NativeSql) {

    fun run(): CleanupRecord {
        val tables = SchemaTables.current(sql)
        val writesAtLastCleanup = TableWriteCounts.atLastCleanup(tables.schema)
        val writes = TableWriteCounts.read(sql)
        val dirty = DirtyTables(sql, tables).since(writesAtLastCleanup, writes)
        TableTruncation(sql).truncate(dirty)
        TableWriteCounts.remember(tables.schema, writes)
        return CleanupRecord(tables, dirty, writes)
    }
}
