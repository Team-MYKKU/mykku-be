package com.example.mykku.member.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("member 테이블 인덱스")
class MemberIndexTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName(
        "회원 식별 조회용 (provider, social_id) UNIQUE 인덱스(V49)와 email·nickname 비유니크 전체 컬럼 인덱스가 있고 " +
            "V38의 (provider, social_id) 비유니크 인덱스는 남지 않으며 기존 인덱스는 그대로다"
    )
    fun `회원 식별 조회 인덱스와 기존 인덱스`() {
        assertThat(memberIndexes()).isEqualTo(
            mapOf(
                "PRIMARY" to IndexShape(listOf("id"), nonUnique = false),
                "member_id" to IndexShape(listOf("member_id"), nonUnique = false),
                "role_id" to IndexShape(listOf("role_id"), nonUnique = true),
                "idx_member_member_id" to IndexShape(listOf("member_id"), nonUnique = true),
                "uk_member_provider_social_id" to IndexShape(listOf("provider", "social_id"), nonUnique = false),
                "idx_member_email" to IndexShape(listOf("email"), nonUnique = true),
                "idx_member_nickname" to IndexShape(listOf("nickname"), nonUnique = true)
            )
        )
    }

    private fun memberIndexes(): Map<String, IndexShape> = jdbcTemplate.queryForList(
        "SELECT INDEX_NAME, COLUMN_NAME, NON_UNIQUE, SUB_PART FROM information_schema.STATISTICS " +
            "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'member' ORDER BY INDEX_NAME, SEQ_IN_INDEX"
    ).groupBy { it["INDEX_NAME"] as String }.mapValues { (_, columns) -> shapeOf(columns) }

    private fun shapeOf(columns: List<Map<String, Any?>>): IndexShape = IndexShape(
        columns = columns.map { it["COLUMN_NAME"] as String },
        nonUnique = columns.all { (it["NON_UNIQUE"] as Number).toInt() == 1 },
        wholeColumns = columns.all { it["SUB_PART"] == null }
    )

    private data class IndexShape(val columns: List<String>, val nonUnique: Boolean, val wholeColumns: Boolean = true)
}
