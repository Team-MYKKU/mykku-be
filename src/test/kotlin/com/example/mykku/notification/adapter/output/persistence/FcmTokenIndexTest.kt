package com.example.mykku.notification.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("fcm_token 테이블 인덱스")
class FcmTokenIndexTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("같은 token 조회용 token 전체 비유니크 인덱스가 있고 기존 PK·회원별 기기 유니크·회원 인덱스는 그대로 남아 있다")
    fun `token 비유니크 인덱스와 기존 인덱스`() {
        val indexes = fcmTokenIndexes()

        assertThat(indexes).containsEntry(TOKEN_INDEX, IndexShape(nonUnique = true, columns = listOf("token")))
        assertThat(indexes).containsEntry("uk_member_device", IndexShape(false, listOf("member_id", "device_id")))
        assertThat(indexes).containsEntry("idx_member", IndexShape(true, listOf("member_id")))
        assertThat(indexes).containsEntry("PRIMARY", IndexShape(false, listOf("id")))
        assertThat(indexes).hasSize(4)
    }

    private fun fcmTokenIndexes(): Map<String, IndexShape> {
        val rows = jdbcTemplate.queryForList(
            "SELECT INDEX_NAME, NON_UNIQUE, COLUMN_NAME, SUB_PART FROM information_schema.STATISTICS " +
                "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'fcm_token' ORDER BY INDEX_NAME, SEQ_IN_INDEX"
        )
        return rows.groupBy { it["INDEX_NAME"] as String }.mapValues { (_, columns) ->
            IndexShape(
                nonUnique = (columns.first()["NON_UNIQUE"] as Number).toInt() == 1,
                columns = columns.map { column -> columnOf(column) }
            )
        }
    }

    private fun columnOf(column: Map<String, Any?>): String {
        val prefix = column["SUB_PART"]?.let { "($it)" } ?: ""
        return "${column["COLUMN_NAME"]}$prefix"
    }

    private data class IndexShape(val nonUnique: Boolean, val columns: List<String>)

    companion object {
        private const val TOKEN_INDEX = "idx_fcm_token_token"
    }
}
