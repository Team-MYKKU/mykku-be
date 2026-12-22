package com.example.mykku.board.adapter.output.persistence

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

@DisplayName("V45 게시판 공개 상태(visibility) 마이그레이션 테스트")
class BoardVisibilityMigrationTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var dataSource: DataSource

    @Test
    @DisplayName(
        "V44 스키마에 있던 게시판은 V45를 올리면 공개(PUBLIC)이고 다른 컬럼은 그대로이며 기록은 성공이고, " +
            "V45 뒤 visibility는 varchar(20) NOT NULL DEFAULT 'PUBLIC'이고 피드 테이블에는 없으며 빼고 넣은 게시판도 공개이고, " +
            "V45 파일이 없는 이전 마이그레이션 목록(되돌린 이전 이미지)으로도 V45가 적용된 스키마의 검증·마이그레이션이 그대로 끝난다"
    )
    fun `V44에서 올리면 기존 게시판은 공개고 빼고 넣은 게시판도 공개이며 V45가 없는 이전 이미지도 검증을 지난다`(@TempDir previous: File) {
        ScratchSchema(dataSource, SCHEMA_SUFFIX).use { scratch ->
            scratch.migrateTo("44")
            insertBoard(scratch, 7L)
            scratch.migrateTo(VERSION)

            assertExistingBoardIsPublic(scratch)
            assertVisibilityColumnAndDefault(scratch)
            assertPreviousImagePasses(scratch, previous)
        }
    }

    private fun assertExistingBoardIsPublic(scratch: ScratchSchema) {
        assertThat(scratch.rows("SELECT id, title, display_order, visibility FROM ${scratch.table(BOARD)}"))
            .containsExactly(listOf(7L, "게시판7", 3, "PUBLIC"))
        assertThat(history(scratch)).containsExactly(listOf(VERSION, "add visibility to board", true))
    }

    private fun assertVisibilityColumnAndDefault(scratch: ScratchSchema) {
        insertBoard(scratch, 9L)

        assertThat(column(scratch, BOARD)).containsExactly(listOf("varchar(20)", "NO", "PUBLIC"))
        assertThat(column(scratch, "feed")).isEmpty()
        assertThat(scratch.rows("SELECT visibility FROM ${scratch.table(BOARD)} WHERE id = 9"))
            .containsExactly(listOf("PUBLIC"))
    }

    private fun assertPreviousImagePasses(scratch: ScratchSchema, previous: File) {
        assertThat(PreviousImageFlyway.copyMigrationsBefore(VERSION.toInt(), previous)).hasSize(VERSION.toInt() - 1)
        val flyway = PreviousImageFlyway.of(dataSource, scratch.name, previous)

        flyway.validate()
        assertThat(flyway.migrate().migrationsExecuted).isZero()
        assertThat(flyway.info().current().version.version).isEqualTo(VERSION)
    }

    private fun insertBoard(scratch: ScratchSchema, id: Long) {
        scratch.update(
            "INSERT INTO ${scratch.table(BOARD)} (id, title, logo, display_order, created_at, updated_at) " +
                "VALUES (?, ?, ?, 3, ?, ?)",
            id, "게시판$id", "https://example.com/$id.png", CREATED_AT, CREATED_AT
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
        const val SCHEMA_SUFFIX = "_v45"
        const val BOARD = "board"
        const val VERSION = "45"
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
