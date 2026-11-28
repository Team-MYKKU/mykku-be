package com.example.mykku.util.dbclean

import com.example.mykku.util.dbclean.CleanupProblemKind.AUTO_INCREMENT_LEFT
import com.example.mykku.util.dbclean.CleanupProblemKind.ROWS_LEFT
import com.example.mykku.util.dbclean.CleanupProblemKind.UNLISTED_TABLE
import com.example.mykku.util.dbclean.CleanupProblemKind.WRITE_COUNT_MISSING
import com.example.mykku.util.dbclean.CleanupProblemKind.WRITTEN_DURING_CLEANUP
import com.example.mykku.util.dbclean.CleanupProblemKind.WRITTEN_SINCE_TRUNCATE
import org.slf4j.LoggerFactory

class CleanupVerification(private val sql: NativeSql) {

    fun verify(record: CleanupRecord) {
        val problems = problems(record)
        check(problems.isEmpty()) { "$FAILURE\n" + problems.joinToString("\n") }
    }

    fun problems(record: CleanupRecord): List<CleanupProblem> {
        val tables = SchemaTables.read(sql)
        if (tables.names.isEmpty()) return emptyList()
        val writesAfter = TableWriteCounts.read(sql)
        return unlisted(record.tables, tables) + rowsLeft(tables) + countersLeft(tables) + updatedLeft(tables) +
            countsMissing(tables, writesAfter) + writtenDuringCleanup(tables, record.writes, writesAfter)
    }

    private fun unlisted(cached: SchemaTables, fresh: SchemaTables): List<CleanupProblem> =
        fresh.names.filterNot { it in cached.names }.map { CleanupProblem(it, UNLISTED_TABLE) }

    private fun rowsLeft(tables: SchemaTables): List<CleanupProblem> = sql.counts(tables.rowCountsQuery)
        .filterValues { it > 0 }
        .map { CleanupProblem(it.key, ROWS_LEFT, "행 ${it.value}개") }

    private fun countersLeft(tables: SchemaTables): List<CleanupProblem> = tables.names
        .associateWith { nextAutoIncrement(it) }
        .filterValues { it > 1 }
        .map { CleanupProblem(it.key, AUTO_INCREMENT_LEFT, "다음 값 ${it.value}") }

    private fun nextAutoIncrement(table: String): Long {
        val ddl = sql.row("SHOW CREATE TABLE `$table`")[1]
        return AUTO_INCREMENT_OPTION.find(ddl)?.groupValues?.get(1)?.toLong() ?: 1L
    }

    private fun updatedLeft(tables: SchemaTables): List<CleanupProblem> =
        SessionVariableOverride.freshStatistics(sql).use { sql.pairs(UPDATED_TABLES) }
            .filterKeys { it in tables.names }
            .map { CleanupProblem(it.key, WRITTEN_SINCE_TRUNCATE, "UPDATE_TIME ${it.value}") }

    private fun countsMissing(tables: SchemaTables, writesAfter: Map<String, Long>): List<CleanupProblem> =
        TableWriteCounts.unrecorded(tables.names, writesAfter).map { CleanupProblem(it, WRITE_COUNT_MISSING) }

    private fun writtenDuringCleanup(
        tables: SchemaTables,
        before: Map<String, Long>,
        after: Map<String, Long>
    ): List<CleanupProblem> = TableWriteCounts.changed(tables.names, before, after)
        .map { CleanupProblem(it, WRITTEN_DURING_CLEANUP, "쓰기 수 ${before[it] ?: 0} → ${after[it] ?: 0}") }

    companion object {
        const val PROPERTY = "dbCleanerVerify"
        private val log = LoggerFactory.getLogger(CleanupVerification::class.java)
        private val AUTO_INCREMENT_OPTION = Regex("""\bAUTO_INCREMENT=(\d+)""")
        private const val UPDATED_TABLES = "SELECT TABLE_NAME, UPDATE_TIME FROM INFORMATION_SCHEMA.TABLES " +
            "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE' AND UPDATE_TIME IS NOT NULL"
        private const val FAILURE = "DatabaseCleaner 검증 모드(-P$PROPERTY=true): 정리 뒤 깨끗하지 않은 테이블"
        private const val ENABLED_LOG = "DatabaseCleaner 검증 모드(-P$PROPERTY=true): 정리할 때마다 모든 테이블을 다시 확인한다"

        val ENABLED: Boolean = enabledBy(System.getProperty(PROPERTY)).also { if (it) log.info(ENABLED_LOG) }

        fun enabledBy(value: String?): Boolean = when (value?.lowercase()) {
            null, "false" -> false
            "true" -> true
            else -> throw IllegalArgumentException("-P${PROPERTY}는 true나 false여야 합니다: '$value'")
        }
    }
}
