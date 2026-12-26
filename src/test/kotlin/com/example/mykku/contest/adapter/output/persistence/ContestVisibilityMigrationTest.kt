package com.example.mykku.contest.adapter.output.persistence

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

@DisplayName("V44 콘테스트 공개 상태(visibility) 마이그레이션 테스트")
class ContestVisibilityMigrationTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var dataSource: DataSource

    @Test
    @DisplayName(
        "V43 스키마에 있던 콘테스트는 V44를 올리면 공개(PUBLIC)이고 다른 컬럼은 그대로이며 기록은 성공이고, " +
            "V44 뒤 visibility는 varchar(20) NOT NULL DEFAULT PUBLIC이라 빼고 넣은 콘테스트도 공개이며, " +
            "V44 파일이 없는 이전 마이그레이션 목록(되돌린 이전 이미지)으로도 V44가 적용된 스키마의 검증·마이그레이션이 그대로 끝난다"
    )
    fun `V43에서 올리면 기존 콘테스트는 공개고 빼고 넣은 콘테스트도 공개이며 V44가 없는 이전 이미지도 검증을 지난다`(@TempDir previous: File) {
        ScratchSchema(dataSource, SCHEMA_SUFFIX).use { scratch ->
            scratch.migrateTo("43")
            insertContest(scratch, 7L)
            scratch.migrateTo(VERSION)

            assertExistingContestIsPublic(scratch)
            assertVisibilityColumnAndDefault(scratch)
            assertPreviousImagePasses(scratch, previous)
        }
    }

    private fun assertExistingContestIsPublic(scratch: ScratchSchema) {
        assertThat(scratch.rows("SELECT id, title, status, visibility FROM ${scratch.table(CONTEST)}"))
            .containsExactly(listOf(7L, "콘테스트7", "ACTIVE", "PUBLIC"))
        assertThat(history(scratch)).containsExactly(listOf(VERSION, "add visibility to contest", true))
    }

    private fun assertVisibilityColumnAndDefault(scratch: ScratchSchema) {
        insertContest(scratch, 9L)

        assertThat(column(scratch)).containsExactly(listOf("varchar(20)", "NO", "PUBLIC"))
        val rows = scratch.rows("SELECT visibility FROM ${scratch.table(CONTEST)} WHERE id = 9")
        assertThat(rows).containsExactly(listOf("PUBLIC"))
    }

    private fun assertPreviousImagePasses(scratch: ScratchSchema, previous: File) {
        assertThat(PreviousImageFlyway.copyMigrationsBefore(VERSION.toInt(), previous)).hasSize(VERSION.toInt() - 1)
        val flyway = PreviousImageFlyway.of(dataSource, scratch.name, previous)

        flyway.validate()
        assertThat(flyway.migrate().migrationsExecuted).isZero()
        assertThat(flyway.info().current().version.version).isEqualTo(VERSION)
    }

    private fun insertContest(scratch: ScratchSchema, id: Long) {
        scratch.update(
            "INSERT INTO ${scratch.table(CONTEST)} (id, title, started_at, expired_at, status, thumbnail_url, " +
                "created_at, updated_at) VALUES (?, ?, ?, ?, 'ACTIVE', ?, ?, ?)",
            id, "콘테스트$id", CREATED_AT, CREATED_AT.plusDays(7), "https://example.com/$id.jpg", CREATED_AT, CREATED_AT
        )
    }

    private fun column(scratch: ScratchSchema): List<List<Any?>> = scratch.rows(
        "SELECT COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT FROM information_schema.COLUMNS " +
            "WHERE TABLE_SCHEMA = '${scratch.name}' AND TABLE_NAME = '$CONTEST' AND COLUMN_NAME = 'visibility'"
    )

    private fun history(scratch: ScratchSchema): List<List<Any?>> = scratch.rows(
        "SELECT version, description, success FROM ${scratch.table("flyway_schema_history")} " +
            "WHERE version = '$VERSION'"
    )

    private companion object {
        const val SCHEMA_SUFFIX = "_v44"
        const val CONTEST = "contest"
        const val VERSION = "44"
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
