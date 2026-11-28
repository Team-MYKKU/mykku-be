package com.example.mykku.util.dbclean

import com.example.mykku.BaseControllerTest
import jakarta.persistence.EntityManager
import jakarta.persistence.PersistenceException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.support.TransactionTemplate

@DisplayName("DatabaseCleaner TRUNCATE: 실패해도 FOREIGN_KEY_CHECKS 복원")
class TableTruncationTest : BaseControllerTest() {

    @Autowired
    private lateinit var entityManager: EntityManager

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Test
    fun `TRUNCATE가 실패해도 같은 연결의 FOREIGN_KEY_CHECKS를 1로 되돌린다`() {
        val observed = onOneConnection { sql ->
            val failure = runCatching { TableTruncation(sql).truncate(listOf("board", MISSING_TABLE)) }
            failure.exceptionOrNull() to sql.text(FOREIGN_KEY_CHECKS)
        }

        assertThat(observed.first).`as`(GUIDE).isInstanceOf(PersistenceException::class.java)
        assertThat(observed.second).`as`(GUIDE).isEqualTo("1")
    }

    private fun <T> onOneConnection(action: (NativeSql) -> T): T = requireNotNull(
        transactionTemplate.execute { status ->
            status.setRollbackOnly()
            action(NativeSql(entityManager))
        }
    )

    private companion object {
        const val FOREIGN_KEY_CHECKS = "SELECT @@SESSION.foreign_key_checks"
        const val MISSING_TABLE = "dbclean_missing_table"
        const val GUIDE = "TRUNCATE가 실패하면 그 풀 연결을 다음 테스트가 FOREIGN_KEY_CHECKS=0인 채로 받는다. " +
            "TableTruncation은 실패해도 1로 되돌린다"
    }
}
