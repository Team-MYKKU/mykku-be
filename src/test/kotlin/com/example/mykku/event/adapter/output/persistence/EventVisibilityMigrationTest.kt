package com.example.mykku.event.adapter.output.persistence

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

@DisplayName("V43 이벤트 공개 상태(visibility) 마이그레이션 테스트")
class EventVisibilityMigrationTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var dataSource: DataSource

    @Test
    @DisplayName(
        "V42 스키마에 있던 이벤트는 V43을 올리면 공개(PUBLIC)이고 다른 컬럼은 그대로이며 기록은 성공이고, " +
            "V43 뒤 visibility는 varchar(20) NOT NULL DEFAULT 'PUBLIC'이라 visibility를 빼고 넣은 이벤트도 공개이며, " +
            "V43 파일이 없는 이전 마이그레이션 목록(되돌린 이전 이미지)으로도 V43이 적용된 스키마의 검증·마이그레이션이 그대로 끝난다"
    )
    fun `V42에서 올리면 기존 이벤트는 공개고 빼고 넣은 이벤트도 공개이며 V43이 없는 이전 이미지도 검증을 지난다`(@TempDir previous: File) {
        ScratchSchema(dataSource, SCHEMA_SUFFIX).use { scratch ->
            scratch.migrateTo("42")
            insertEvent(scratch, 7L)
            scratch.migrateTo(VERSION)

            assertExistingEventIsPublic(scratch)
            assertVisibilityColumnAndDefault(scratch)
            assertPreviousImagePasses(scratch, previous)
        }
    }

    private fun assertExistingEventIsPublic(scratch: ScratchSchema) {
        assertThat(scratch.rows("SELECT id, title, type, visibility FROM ${scratch.table(EVENT)}"))
            .containsExactly(listOf(7L, "이벤트7", "GENERAL", "PUBLIC"))
        assertThat(history(scratch)).containsExactly(listOf(VERSION, "add visibility to event", true))
    }

    private fun assertVisibilityColumnAndDefault(scratch: ScratchSchema) {
        insertEvent(scratch, 9L)

        assertThat(column(scratch)).containsExactly(listOf("varchar(20)", "NO", "PUBLIC"))
        assertThat(scratch.rows("SELECT visibility FROM ${scratch.table(EVENT)} WHERE id = 9"))
            .containsExactly(listOf("PUBLIC"))
    }

    private fun assertPreviousImagePasses(scratch: ScratchSchema, previous: File) {
        assertThat(PreviousImageFlyway.copyMigrationsBefore(VERSION.toInt(), previous)).hasSize(VERSION.toInt() - 1)
        val flyway = PreviousImageFlyway.of(dataSource, scratch.name, previous)

        flyway.validate()
        assertThat(flyway.migrate().migrationsExecuted).isZero()
        assertThat(flyway.info().current().version.version).isEqualTo(VERSION)
    }

    private fun insertEvent(scratch: ScratchSchema, id: Long) {
        scratch.update(
            "INSERT INTO ${scratch.table(EVENT)} (id, title, started_at, expired_at, status, thumbnail_url, " +
                "created_at, updated_at) VALUES (?, ?, ?, ?, 'ACTIVE', ?, ?, ?)",
            id, "이벤트$id", CREATED_AT, CREATED_AT.plusDays(7), "https://example.com/$id.jpg", CREATED_AT, CREATED_AT
        )
    }

    private fun column(scratch: ScratchSchema): List<List<Any?>> = scratch.rows(
        "SELECT COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT FROM information_schema.COLUMNS " +
            "WHERE TABLE_SCHEMA = '${scratch.name}' AND TABLE_NAME = '$EVENT' AND COLUMN_NAME = 'visibility'"
    )

    private fun history(scratch: ScratchSchema): List<List<Any?>> = scratch.rows(
        "SELECT version, description, success FROM ${scratch.table("flyway_schema_history")} " +
            "WHERE version = '$VERSION'"
    )

    private companion object {
        const val SCHEMA_SUFFIX = "_v43"
        const val EVENT = "event"
        const val VERSION = "43"
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
