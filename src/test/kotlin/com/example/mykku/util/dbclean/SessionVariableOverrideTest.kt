package com.example.mykku.util.dbclean

import com.example.mykku.BaseControllerTest
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.support.TransactionTemplate

@DisplayName("DatabaseCleaner 세션 변수: 블록 안에서만 바꾸고 원래 값으로 되돌린다")
class SessionVariableOverrideTest : BaseControllerTest() {

    @Autowired
    private lateinit var entityManager: EntityManager

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Test
    fun `FOREIGN_KEY_CHECKS는 블록 안에서만 0이다`() {
        val observed = onOneConnection { sql ->
            val inside = SessionVariableOverride.foreignKeyChecksOff(sql).use { sql.text(FOREIGN_KEY_CHECKS) }
            inside to sql.text(FOREIGN_KEY_CHECKS)
        }

        assertThat(observed).isEqualTo("0" to "1")
    }

    private fun <T> onOneConnection(action: (NativeSql) -> T): T =
        requireNotNull(transactionTemplate.execute { action(NativeSql(entityManager)) })

    private companion object {
        const val FOREIGN_KEY_CHECKS = "SELECT @@SESSION.foreign_key_checks"
    }
}
