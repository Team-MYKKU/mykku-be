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

    @Test
    fun `information_schema_stats_expiry는 블록 안에서만 0이고 그 연결의 원래 값으로 돌아온다`() {
        val observed = onOneConnection { sql ->
            withStatsExpiry(sql, CUSTOM_EXPIRY) {
                val inside = SessionVariableOverride.freshStatistics(sql).use { sql.text(STATS_EXPIRY) }
                inside to sql.text(STATS_EXPIRY)
            }
        }

        assertThat(observed).isEqualTo("0" to CUSTOM_EXPIRY)
    }

    @Test
    fun `블록에서 예외가 나도 information_schema_stats_expiry를 원래 값으로 되돌린다`() {
        val observed = onOneConnection { sql ->
            withStatsExpiry(sql, CUSTOM_EXPIRY) {
                runCatching { SessionVariableOverride.freshStatistics(sql).use { error("블록 실패") } }
                sql.text(STATS_EXPIRY)
            }
        }

        assertThat(observed).isEqualTo(CUSTOM_EXPIRY)
    }

    private fun <T> withStatsExpiry(sql: NativeSql, value: String, action: () -> T): T {
        val original = sql.text(STATS_EXPIRY)
        sql.update("SET SESSION information_schema_stats_expiry = $value")
        try {
            return action()
        } finally {
            sql.update("SET SESSION information_schema_stats_expiry = $original")
        }
    }

    private fun <T> onOneConnection(action: (NativeSql) -> T): T =
        requireNotNull(transactionTemplate.execute { action(NativeSql(entityManager)) })

    private companion object {
        const val FOREIGN_KEY_CHECKS = "SELECT @@SESSION.foreign_key_checks"
        const val STATS_EXPIRY = "SELECT @@SESSION.information_schema_stats_expiry"
        const val CUSTOM_EXPIRY = "123"
    }
}
