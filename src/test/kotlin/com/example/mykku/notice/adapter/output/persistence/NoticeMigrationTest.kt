package com.example.mykku.notice.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.util.ScratchSchema
import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.jdbc.DataSourceBuilder
import org.springframework.core.io.ClassPathResource
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.SimpleDriverDataSource
import java.io.File
import java.time.LocalDateTime
import javax.sql.DataSource

@DisplayName("V41 공지사항 테이블 마이그레이션 테스트")
class NoticeMigrationTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var dataSource: DataSource

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName(
        "V40까지 올린 스키마(게시판 행이 있음)에 V41을 올리면 notice 테이블이 생기고 기존 행과 기록은 그대로 성공이며, " +
            "V40에서 올린 notice 테이블 정의는 빈 스키마에서 끝까지 올린 테스트 스키마의 정의와 같고, " +
            "V41 파일이 없는 이전 마이그레이션 목록(되돌린 이전 이미지)으로도 V41이 적용된 스키마의 검증·마이그레이션이 그대로 끝난다"
    )
    fun `V40 스키마에 V41을 올리면 notice가 생기고 정의는 전체 마이그레이션과 같으며 V41이 없는 이전 이미지도 검증을 지난다`(@TempDir previous: File) {
        val fullMigration = createTable(jdbcTemplate, NOTICE)

        ScratchSchema(dataSource, SCHEMA_SUFFIX).use { scratch ->
            scratch.migrateTo("40")
            insertBoard(scratch, 7L)
            assertThat(tables(scratch)).doesNotContain(NOTICE)

            scratch.migrateTo(NOTICE_VERSION)

            assertNoticeAddedOverExistingRows(scratch)
            assertSameDefinitionAsFullMigration(scratch, fullMigration)
            assertPreviousImagePasses(scratch, previous)
        }
    }

    private fun assertNoticeAddedOverExistingRows(scratch: ScratchSchema) {
        assertThat(tables(scratch)).contains(NOTICE)
        assertThat(scratch.rows("SELECT id, display_order FROM ${scratch.table("board")}"))
            .containsExactly(listOf<Any>(7L, 0))
        assertThat(history(scratch)).containsExactly(listOf(NOTICE_VERSION, "add notice table", true))
    }

    private fun assertSameDefinitionAsFullMigration(scratch: ScratchSchema, fullMigration: String) {
        val fromV40 = createTable(JdbcTemplate(scratchDataSource()), scratch.table(NOTICE))

        assertThat(fromV40).isEqualTo(fullMigration)
    }

    private fun assertPreviousImagePasses(scratch: ScratchSchema, previous: File) {
        copyMigrationsBefore(NOTICE_VERSION, previous)
        val flyway = previousImageFlyway(scratch.name, previous)

        flyway.validate()
        assertThat(flyway.migrate().migrationsExecuted).isZero()
        assertThat(flyway.info().current().version.version).isEqualTo(NOTICE_VERSION)
    }

    private fun previousImageFlyway(schema: String, migrations: File): Flyway {
        return Flyway.configure().dataSource(scratchDataSource()).schemas(schema)
            .baselineOnMigrate(true).baselineVersion("0")
            .locations("filesystem:${migrations.absolutePath}").load()
    }

    private fun copyMigrationsBefore(version: String, target: File) {
        val all = ClassPathResource("db/migration").file.listFiles().orEmpty()
        val previous = all.filter { versionOf(it.name).toInt() < version.toInt() }
        assertThat(previous).hasSize(version.toInt() - 1)
        previous.forEach { it.copyTo(File(target, it.name)) }
    }

    private fun versionOf(fileName: String): String = fileName.removePrefix("V").substringBefore("__")

    private fun scratchDataSource(): DataSource =
        DataSourceBuilder.derivedFrom(dataSource).type(SimpleDriverDataSource::class.java).build()

    private fun tables(scratch: ScratchSchema): List<String> {
        return scratch.rows("SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA = '${scratch.name}'")
            .map { it.single() as String }
    }

    private fun history(scratch: ScratchSchema): List<List<Any?>> {
        return scratch.rows(
            "SELECT version, description, success FROM ${scratch.table("flyway_schema_history")} " +
                "WHERE version = '$NOTICE_VERSION'"
        )
    }

    private fun createTable(jdbc: JdbcTemplate, table: String): String {
        return jdbc.queryForMap("SHOW CREATE TABLE $table")["Create Table"] as String
    }

    private fun insertBoard(scratch: ScratchSchema, id: Long) {
        scratch.update(
            "INSERT INTO ${scratch.table("board")} (id, title, logo, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
            id, "게시판$id", "https://cdn.example.com/board/$id.png", CREATED_AT, CREATED_AT
        )
    }

    private companion object {
        const val SCHEMA_SUFFIX = "_v41"
        const val NOTICE = "notice"
        const val NOTICE_VERSION = "41"
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
