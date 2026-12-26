package com.example.mykku.achievement.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.util.PreviousImageFlyway
import com.example.mykku.util.ScratchSchema
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.entry
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.io.File
import javax.sql.DataSource

@DisplayName("activity_outbox 테이블 스키마 고정(V50, BUG-05)")
class ActivityOutboxSchemaTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    @Test
    @DisplayName("컬럼은 이름·타입·NULL 여부·기본값이 V50 그대로다")
    fun `컬럼 정의`() {
        val columns = jdbcTemplate.query(
            "SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT, EXTRA FROM information_schema.COLUMNS " +
                "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = '$TABLE' ORDER BY ORDINAL_POSITION"
        ) { row, _ -> (1..5).joinToString(" ") { row.getString(it) ?: "NULL" } }

        assertThat(columns).containsExactly(
            "id bigint NO NULL auto_increment",
            "member_id bigint NO NULL ",
            "activity_type varchar(50) NO NULL ",
            "attempts int NO 0 ",
            "created_at datetime(6) NO NULL "
        )
    }

    @Test
    @DisplayName("인덱스는 PK(id)와 같은 회원의 미처리 행 조회용 member_id 비유니크 인덱스뿐이고 UNIQUE가 없다")
    fun `인덱스`() {
        val indexes = jdbcTemplate.queryForList(
            "SELECT INDEX_NAME, COLUMN_NAME, NON_UNIQUE FROM information_schema.STATISTICS " +
                "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = '$TABLE' ORDER BY INDEX_NAME, SEQ_IN_INDEX"
        ).groupBy({ it["INDEX_NAME"] as String }, { "${it["COLUMN_NAME"]}:${it["NON_UNIQUE"]}" })

        assertThat(indexes).containsOnly(
            entry("PRIMARY", listOf("id:0")),
            entry("idx_activity_outbox_member_id", listOf("member_id:1"))
        )
    }

    @Test
    @DisplayName("외래 키가 없어 회원 탈퇴·삭제와 묶이지 않는다")
    fun `외래 키 없음`() {
        val constraints = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM information_schema.REFERENTIAL_CONSTRAINTS WHERE CONSTRAINT_SCHEMA = DATABASE() " +
                "AND (TABLE_NAME = '$TABLE' OR REFERENCED_TABLE_NAME = '$TABLE')",
            Long::class.java
        )

        assertThat(constraints).isZero()
    }

    @Test
    @DisplayName("V50에 문자셋 절이 없어 테이블과 문자 컬럼의 콜레이션은 스키마 기본값(utf8mb4) 그대로다")
    fun `문자셋은 스키마 기본값`() {
        val schemaDefault = jdbcTemplate.queryForObject(
            "SELECT DEFAULT_COLLATION_NAME FROM information_schema.SCHEMATA WHERE SCHEMA_NAME = DATABASE()",
            String::class.java
        )
        val table = jdbcTemplate.queryForObject(
            "SELECT TABLE_COLLATION FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() " +
                "AND TABLE_NAME = '$TABLE'",
            String::class.java
        )

        assertThat(schemaDefault).startsWith("utf8mb4_")
        assertThat(table).isEqualTo(schemaDefault)
    }

    @Test
    @DisplayName(
        "V50까지만 이관한 스크래치 스키마에 V50 파일이 없는 이전 마이그레이션 목록(되돌린 이전 이미지)으로 검증·마이그레이션해도 " +
            "그대로 끝나고 현재 버전이 V50이다(V51 이후가 생겨도 V50 기준)"
    )
    fun `이전 이미지 검증`(@TempDir previous: File) {
        assertThat(PreviousImageFlyway.copyMigrationsBefore(VERSION, previous)).hasSize(VERSION - 1)
        ScratchSchema(dataSource, SCHEMA_SUFFIX).use { scratch ->
            scratch.migrateTo(VERSION.toString())
            val flyway = PreviousImageFlyway.of(dataSource, scratch.name, previous)

            flyway.validate()
            assertThat(flyway.migrate().migrationsExecuted).isZero()
            assertThat(flyway.info().current().version.version).isEqualTo(VERSION.toString())
        }
    }

    private companion object {
        const val TABLE = "activity_outbox"
        const val VERSION = 50
        const val SCHEMA_SUFFIX = "_v50"
    }
}
