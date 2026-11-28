package com.example.mykku.util.dbclean

import com.example.mykku.BaseControllerTest
import com.example.mykku.util.dbclean.CleanupProblemKind.AUTO_INCREMENT_LEFT
import com.example.mykku.util.dbclean.CleanupProblemKind.ROWS_LEFT
import com.example.mykku.util.dbclean.CleanupProblemKind.UNLISTED_TABLE
import com.example.mykku.util.dbclean.CleanupProblemKind.WRITTEN_DURING_CLEANUP
import com.example.mykku.util.dbclean.CleanupProblemKind.WRITTEN_SINCE_TRUNCATE
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate

@DisplayName("DatabaseCleaner 검증 모드: 정리 뒤 상태를 판별과 다른 질의로 다시 본다")
class CleanupVerificationTest : BaseControllerTest() {

    @Autowired
    private lateinit var entityManager: EntityManager

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    fun `정리되지 않은 테이블을 남은 행·AUTO_INCREMENT·커밋된 쓰기·정리 중 쓰기로 알린다`() {
        val record = recordOfCleanSchema()
        jdbcTemplate.update(BOARD_INSERT)

        val problems = inTransaction { CleanupVerification(it).problems(record) }

        assertThat(problems.map { it.table to it.kind }).containsExactlyInAnyOrder(
            "board" to ROWS_LEFT,
            "board" to AUTO_INCREMENT_LEFT,
            "board" to WRITTEN_SINCE_TRUNCATE,
            "board" to WRITTEN_DURING_CLEANUP
        )
    }

    @Test
    fun `정리 대상 목록에 없는 테이블을 알린다`() {
        val record = recordOfCleanSchema()
        val tables = record.tables
        val partial = SchemaTables(tables.schema, tables.names - "report", tables.names)

        val problems = inTransaction {
            CleanupVerification(it).problems(CleanupRecord(partial, listOf(), record.writes))
        }

        assertThat(problems.map { it.table to it.kind }).containsExactly("report" to UNLISTED_TABLE)
    }

    @Test
    fun `정리된 스키마에서는 아무것도 알리지 않는다`() {
        val record = recordOfCleanSchema()

        val problems = inTransaction { CleanupVerification(it).problems(record) }

        assertThat(problems).isEmpty()
    }

    @Test
    fun `알릴 것이 있으면 검증이 실패한다`() {
        val record = recordOfCleanSchema()
        jdbcTemplate.update(BOARD_INSERT)

        assertThatThrownBy { inTransaction { CleanupVerification(it).verify(record) } }
            .isInstanceOf(IllegalStateException::class.java)
    }

    private fun recordOfCleanSchema(): CleanupRecord =
        inTransaction { CleanupRecord(SchemaTables.current(it), listOf(), TableWriteCounts.read(it)) }

    private fun <T> inTransaction(action: (NativeSql) -> T): T =
        requireNotNull(transactionTemplate.execute { action(NativeSql(entityManager)) })

    private companion object {
        const val BOARD_INSERT = "INSERT INTO board (title, logo, created_at, updated_at) " +
            "VALUES ('가드', 'guard.png', '2001-01-01 00:00:00', '2001-01-01 00:00:00')"
    }
}
