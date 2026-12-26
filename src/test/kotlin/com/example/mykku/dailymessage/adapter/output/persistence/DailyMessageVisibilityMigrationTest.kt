package com.example.mykku.dailymessage.adapter.output.persistence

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

@DisplayName("V48 하루 덕담 공개 상태(visibility) 마이그레이션 테스트")
class DailyMessageVisibilityMigrationTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var dataSource: DataSource

    @Test
    @DisplayName(
        "V47 스키마에 있던 덕담은 V48을 올리면 공개(PUBLIC)이고 다른 컬럼은 그대로이며 기록은 성공이고, " +
            "V48 뒤 visibility는 varchar(20) NOT NULL DEFAULT 'PUBLIC'이고 댓글 테이블에는 없으며 빼고 넣은 덕담도 공개이고, " +
            "V48 파일이 없는 이전 마이그레이션 목록(되돌린 이전 이미지)으로도 V48이 적용된 스키마의 검증·마이그레이션이 그대로 끝난다"
    )
    fun `V47에서 올리면 기존 덕담은 공개고 빼고 넣은 덕담도 공개이며 V48이 없는 이전 이미지도 검증을 지난다`(@TempDir previous: File) {
        ScratchSchema(dataSource, SCHEMA_SUFFIX).use { scratch ->
            scratch.migrateTo("47")
            insertMessage(scratch, 7L)
            scratch.migrateTo(VERSION)

            assertExistingMessageIsPublic(scratch)
            assertVisibilityColumnAndDefault(scratch)
            assertPreviousImagePasses(scratch, previous)
        }
    }

    private fun assertExistingMessageIsPublic(scratch: ScratchSchema) {
        assertThat(scratch.rows("SELECT id, title, CAST(date AS CHAR), visibility FROM ${scratch.table(MESSAGE)}"))
            .containsExactly(listOf(7L, "덕담7", "2026-12-01", "PUBLIC"))
        assertThat(history(scratch)).containsExactly(listOf(VERSION, "add visibility to daily message", true))
    }

    private fun assertVisibilityColumnAndDefault(scratch: ScratchSchema) {
        insertMessage(scratch, 9L)

        assertThat(column(scratch, MESSAGE)).containsExactly(listOf("varchar(20)", "NO", "PUBLIC"))
        assertThat(column(scratch, "daily_message_comment")).isEmpty()
        assertThat(scratch.rows("SELECT visibility FROM ${scratch.table(MESSAGE)} WHERE id = 9"))
            .containsExactly(listOf("PUBLIC"))
    }

    private fun assertPreviousImagePasses(scratch: ScratchSchema, previous: File) {
        assertThat(PreviousImageFlyway.copyMigrationsBefore(VERSION.toInt(), previous)).hasSize(VERSION.toInt() - 1)
        val flyway = PreviousImageFlyway.of(dataSource, scratch.name, previous)

        flyway.validate()
        assertThat(flyway.migrate().migrationsExecuted).isZero()
        assertThat(flyway.info().current().version.version).isEqualTo(VERSION)
    }

    private fun insertMessage(scratch: ScratchSchema, id: Long) {
        scratch.update(
            "INSERT INTO ${scratch.table(MESSAGE)} (id, title, content, date, created_at, updated_at) " +
                "VALUES (?, ?, ?, ?, ?, ?)",
            id, "덕담$id", "좋은 하루", CREATED_AT.toLocalDate(), CREATED_AT, CREATED_AT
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
        const val SCHEMA_SUFFIX = "_v47"
        const val MESSAGE = "daily_message"
        const val VERSION = "48"
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
