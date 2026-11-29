package com.example.mykku.util

import com.example.mykku.BaseControllerTest
import com.example.mykku.util.dbclean.NativeSql
import com.example.mykku.util.dbclean.SchemaTables
import com.example.mykku.util.dbclean.TableWriteCounts
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationContext
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate

@DisplayName("DatabaseCleaner: 더러워진 테이블만 TRUNCATE")
class DatabaseCleanerTest : BaseControllerTest() {

    @Autowired
    private lateinit var applicationContext: ApplicationContext

    @Autowired
    private lateinit var entityManager: EntityManager

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    fun `JPA 저장·삽입 뒤 삭제·롤백된 삽입·음수 ID 행을 정리하면 모든 테이블이 비고 다음 AUTO_INCREMENT가 1이다`() {
        createAndSaveMember()
        jdbcTemplate.update(BOARD_INSERT)
        jdbcTemplate.update("DELETE FROM board")
        insertRoleAndRollBack()
        jdbcTemplate.update(FAN_NOTE_NEGATIVE_ID_INSERT)

        cleanup()

        assertThat(rowsLeft()).`as`(GUIDE).isEmpty()
        assertThat(countersLeft()).`as`(GUIDE).isEmpty()
    }

    @Test
    fun `AUTO_INCREMENT만 올라간 테이블도 모두 정리한다`() {
        cacheStatistics(tableNames())
        tableNames().forEach { jdbcTemplate.execute("ALTER TABLE `$it` AUTO_INCREMENT = 7") }

        cleanup()

        assertThat(countersLeft()).`as`(GUIDE).isEmpty()
    }

    @Test
    fun `쓰기 수가 놓쳐도 남은 행은 행 검사로 찾는다`() {
        jdbcTemplate.update(FAN_NOTE_NEGATIVE_ID_INSERT)
        hideWritesFromWriteCounts()

        cleanup()

        assertThat(rowsLeft()).`as`(GUIDE).isEmpty()
    }

    @Test
    fun `쓰기 수가 놓쳐도 행 없이 올라간 AUTO_INCREMENT는 information_schema 캐시를 거치지 않고 찾는다`() {
        cacheStatistics(listOf("board"))
        jdbcTemplate.update(BOARD_INSERT)
        jdbcTemplate.update("DELETE FROM board")
        hideWritesFromWriteCounts()

        cleanup()

        assertThat(countersLeft()).`as`(GUIDE).isEmpty()
    }

    @Test
    fun `행과 AUTO_INCREMENT가 그대로여도 쓰기가 있었던 테이블은 TRUNCATE한다`() {
        val before = tableId("board")
        jdbcTemplate.update(BOARD_NEGATIVE_ID_INSERT)
        jdbcTemplate.update("DELETE FROM board")

        cleanup()

        assertThat(tableId("board")).`as`(GUIDE).isNotEqualTo(before)
    }

    @Test
    fun `지난 정리 뒤 아무도 쓰지 않았으면 어떤 테이블도 TRUNCATE하지 않는다`() {
        val before = tableIds()

        cleanup()

        assertThat(tableIds()).`as`(GUIDE).isEqualTo(before)
    }

    @Test
    fun `테스트 트랜잭션 안에서는 정리하지 않고 실패한다`() {
        transactionTemplate.execute {
            assertThatThrownBy { cleanup() }.isInstanceOf(IllegalStateException::class.java)
        }
    }

    private fun cleanup() {
        DatabaseCleaner().cleanup(applicationContext)
    }

    private fun insertRoleAndRollBack() {
        transactionTemplate.execute { status ->
            jdbcTemplate.update(ROLE_INSERT)
            status.setRollbackOnly()
        }
    }

    private fun cacheStatistics(tables: List<String>) {
        tables.forEach { jdbcTemplate.queryForList("ANALYZE TABLE `$it`") }
    }

    private fun hideWritesFromWriteCounts() {
        transactionTemplate.execute {
            val sql = NativeSql(entityManager)
            TableWriteCounts.remember(SchemaTables.current(sql).schema, TableWriteCounts.read(sql))
        }
    }

    private fun tableNames(): List<String> = jdbcTemplate.queryForList(TABLE_NAMES, String::class.java).requireNoNulls()

    private fun rowsLeft(): Map<String, Long> = tableNames()
        .associateWith { jdbcTemplate.queryForObject("SELECT COUNT(*) FROM `$it`", Long::class.java) ?: 0L }
        .filterValues { it > 0 }

    private fun countersLeft(): Map<String, String> = tableNames()
        .associateWith { jdbcTemplate.queryForMap("SHOW CREATE TABLE `$it`")["Create Table"].toString() }
        .filterValues { AUTO_INCREMENT_OPTION.containsMatchIn(it) }

    private fun tableIds(): Map<String, Long> = tableNames().associateWith { tableId(it) }

    private fun tableId(table: String): Long = jdbcTemplate.queryForObject(
        "SELECT TABLE_ID FROM information_schema.INNODB_TABLES WHERE NAME = CONCAT(DATABASE(), '/', ?)",
        Long::class.java,
        table
    ) ?: 0L

    private companion object {
        const val GUIDE = "DatabaseCleaner는 행이 있거나, 다음 AUTO_INCREMENT가 1을 넘었거나, performance_schema 쓰기 수가 " +
            "지난 정리 때와 다른 테이블을 TRUNCATE한다. 정리 뒤에는 모든 테이블이 비고 다음 AUTO_INCREMENT가 1이어야 한다"
        const val TABLE_NAMES = "SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES " +
            "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE' AND TABLE_NAME NOT LIKE 'flyway_%'"
        const val TIMESTAMPS = "'2001-01-01 00:00:00', '2001-01-01 00:00:00'"
        const val BOARD_INSERT = "INSERT INTO board (title, logo, created_at, updated_at) " +
            "VALUES ('가드', 'guard.png', $TIMESTAMPS)"
        const val BOARD_NEGATIVE_ID_INSERT = "INSERT INTO board (id, title, logo, created_at, updated_at) " +
            "VALUES (-1, '가드', 'guard.png', $TIMESTAMPS)"
        const val FAN_NOTE_NEGATIVE_ID_INSERT = "INSERT INTO fan_note (id, title, production_date, created_at, " +
            "updated_at) VALUES (-1, '가드', '2001-01-01', $TIMESTAMPS)"
        const val ROLE_INSERT = "INSERT INTO role (name, created_at, updated_at) VALUES ('가드', $TIMESTAMPS)"
        val AUTO_INCREMENT_OPTION = Regex("""\bAUTO_INCREMENT=\d+""")
    }
}
