package com.example.mykku.notice.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.entry
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("notice 테이블 스키마 고정(V41)")
class NoticeSchemaTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("인덱스는 PK(id)와 가시성·최신 조회용 (status, published_at, id) 두 개뿐이다")
    fun `인덱스`() {
        val indexes = jdbcTemplate.queryForList(
            "SELECT INDEX_NAME, COLUMN_NAME FROM information_schema.STATISTICS " +
                "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'notice' ORDER BY INDEX_NAME, SEQ_IN_INDEX"
        ).groupBy({ it["INDEX_NAME"] as String }, { it["COLUMN_NAME"] as String })

        assertThat(indexes).containsOnly(
            entry("PRIMARY", listOf("id")),
            entry("idx_notice_status_published_at_id", listOf("status", "published_at", "id"))
        )
    }

    @Test
    @DisplayName("컬럼은 이름·타입·NULL 여부·기본값이 V41 그대로다")
    fun `컬럼 정의`() {
        val columns = jdbcTemplate.query(
            "SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT, EXTRA FROM information_schema.COLUMNS " +
                "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'notice' ORDER BY ORDINAL_POSITION"
        ) { row, _ -> (1..5).joinToString(" ") { row.getString(it) ?: "NULL" } }

        assertThat(columns).containsExactly(
            "id bigint NO NULL auto_increment",
            "title varchar(100) NO NULL ",
            "content text NO NULL ",
            "status varchar(20) NO NULL ",
            "is_pinned tinyint(1) NO 0 ",
            "published_at datetime(6) YES NULL ",
            "created_at datetime(6) NO NULL ",
            "updated_at datetime(6) NO NULL "
        )
    }

    @Test
    @DisplayName("외래 키가 없다(회원·이벤트와 묶이지 않는다)")
    fun `외래 키 없음`() {
        val constraints = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM information_schema.REFERENTIAL_CONSTRAINTS " +
                "WHERE CONSTRAINT_SCHEMA = DATABASE() AND (TABLE_NAME = 'notice' OR REFERENCED_TABLE_NAME = 'notice')",
            Long::class.java
        )

        assertThat(constraints).isZero()
    }

    @Test
    @DisplayName("V41에 문자셋 절이 없어 테이블과 문자 컬럼의 콜레이션은 스키마 기본값(utf8mb4) 그대로다")
    fun `문자셋은 스키마 기본값`() {
        val schemaDefault = jdbcTemplate.queryForObject(
            "SELECT DEFAULT_COLLATION_NAME FROM information_schema.SCHEMATA WHERE SCHEMA_NAME = DATABASE()",
            String::class.java
        )
        val table = jdbcTemplate.queryForObject(
            "SELECT TABLE_COLLATION FROM information_schema.TABLES " +
                "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'notice'",
            String::class.java
        )

        assertThat(schemaDefault).startsWith("utf8mb4_")
        assertThat(table).isEqualTo(schemaDefault)
        assertThat(textColumnCollations())
            .isEqualTo(mapOf("title" to schemaDefault, "content" to schemaDefault, "status" to schemaDefault))
    }

    private fun textColumnCollations(): Map<String, String> = jdbcTemplate.queryForList(
        "SELECT COLUMN_NAME, COLLATION_NAME FROM information_schema.COLUMNS " +
            "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'notice' AND COLLATION_NAME IS NOT NULL"
    ).associate { it["COLUMN_NAME"] as String to it["COLLATION_NAME"] as String }
}
