package com.example.mykku.fannote.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.util.PreviousImageFlyway
import com.example.mykku.util.ScratchSchema
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.beans.factory.annotation.Autowired
import java.io.File
import java.time.LocalDateTime
import javax.sql.DataSource

@DisplayName("V47 덕질노트 공개 상태(visibility) 마이그레이션 테스트")
class FanNoteVisibilityMigrationTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var dataSource: DataSource

    @Test
    @DisplayName(
        "V46 스키마에 있던 덕질노트는 V47을 올리면 공개(PUBLIC)이고 다른 컬럼은 그대로이며 기록은 성공이고, " +
            "V47 뒤 visibility는 varchar(20) NOT NULL DEFAULT 'PUBLIC'이고 페이지 테이블에는 없으며 빼고 넣은 덕질노트도 공개이고, " +
            "V47 파일이 없는 이전 마이그레이션 목록(되돌린 이전 이미지)으로도 V47이 적용된 스키마의 검증·마이그레이션이 그대로 끝난다"
    )
    fun `V46에서 올리면 기존 덕질노트는 공개고 빼고 넣은 덕질노트도 공개이며 V47이 없는 이전 이미지도 검증을 지난다`(@TempDir previous: File) {
        ScratchSchema(dataSource, SCHEMA_SUFFIX).use { scratch ->
            scratch.migrateTo("46")
            insertNote(scratch, 7L)
            scratch.migrateTo(VERSION)

            assertExistingNoteIsPublic(scratch)
            assertVisibilityColumnAndDefault(scratch)
            assertPreviousImagePasses(scratch, previous)
        }
    }

    private fun assertExistingNoteIsPublic(scratch: ScratchSchema) {
        assertThat(scratch.rows("SELECT id, title, visibility FROM ${scratch.table(NOTE)}"))
            .containsExactly(listOf(7L, "덕질노트7", "PUBLIC"))
        assertThat(history(scratch)).containsExactly(listOf(VERSION, "add visibility to fan note", true))
    }

    private fun assertVisibilityColumnAndDefault(scratch: ScratchSchema) {
        insertNote(scratch, 9L)

        assertThat(column(scratch, NOTE)).containsExactly(listOf("varchar(20)", "NO", "PUBLIC"))
        assertThat(column(scratch, "fan_note_page")).isEmpty()
        assertThat(scratch.rows("SELECT visibility FROM ${scratch.table(NOTE)} WHERE id = 9"))
            .containsExactly(listOf("PUBLIC"))
    }

    private fun assertPreviousImagePasses(scratch: ScratchSchema, previous: File) {
        assertThat(PreviousImageFlyway.copyMigrationsBefore(VERSION.toInt(), previous)).hasSize(VERSION.toInt() - 1)
        val flyway = PreviousImageFlyway.of(dataSource, scratch.name, previous)

        flyway.validate()
        assertThat(flyway.migrate().migrationsExecuted).isZero()
        assertThat(flyway.info().current().version.version).isEqualTo(VERSION)
    }

    private fun insertNote(scratch: ScratchSchema, id: Long) {
        scratch.update(
            "INSERT INTO ${scratch.table(NOTE)} (id, title, production_date, created_at, updated_at) " +
                "VALUES (?, ?, ?, ?, ?)",
            id, "덕질노트$id", CREATED_AT.toLocalDate(), CREATED_AT, CREATED_AT
        )
    }

    private fun column(scratch: ScratchSchema, table: String): List<List<Any?>> = scratch.rows(
        "SELECT COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT FROM information_schema.COLUMNS " +
            "WHERE TABLE_SCHEMA = '${scratch.name}' AND TABLE_NAME = '$table' AND COLUMN_NAME = 'visibility'"
    )

    private fun history(scratch: ScratchSchema): List<List<Any?>> = scratch.rows(
        "SELECT version, description, success FROM ${scratch.table("flyway_schema_history")} " +
            "WHERE version = '$VERSION'"
    )

    private companion object {
        const val SCHEMA_SUFFIX = "_v46"
        const val NOTE = "fan_note"
        const val VERSION = "47"
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
