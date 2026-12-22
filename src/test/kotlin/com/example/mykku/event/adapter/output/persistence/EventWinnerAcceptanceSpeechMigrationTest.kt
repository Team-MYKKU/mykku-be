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

@DisplayName("V45 이벤트 당첨 수상 소감(acceptance_speech) 마이그레이션 테스트")
class EventWinnerAcceptanceSpeechMigrationTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var dataSource: DataSource

    @Test
    @DisplayName("V44 스키마에 있던 당첨 행은 V45를 올리면 소감이 빈 문자열이고 다른 컬럼은 그대로이며 기록은 성공이다")
    fun `V44에서 올리면 기존 당첨 행의 소감은 빈 문자열이다`() {
        ScratchSchema(dataSource, SCHEMA_SUFFIX).use { scratch ->
            scratch.migrateTo("44")
            insertWinner(scratch, 7L)
            scratch.migrateTo(VERSION)

            assertThat(scratch.rows("SELECT $WINNER_COLUMNS, acceptance_speech FROM ${scratch.table(WINNER)}"))
                .containsExactly(listOf(7L, 7L, 7L, CREATED_AT, UPDATED_AT, ""))
            assertThat(history(scratch)).containsExactly(listOf(VERSION, "add acceptance speech to event winner", true))
        }
    }

    @Test
    @DisplayName("V45 뒤 acceptance_speech는 varchar(1000) NOT NULL DEFAULT ''이고, 소감을 빼고 넣은 당첨 행(이전 이미지 INSERT)은 빈 문자열이다")
    fun `acceptance_speech 컬럼 정의와 기본값`() {
        ScratchSchema(dataSource, SCHEMA_SUFFIX).use { scratch ->
            scratch.migrateTo(VERSION)
            insertWinner(scratch, 9L)

            assertThat(column(scratch)).containsExactly(listOf("varchar(1000)", "NO", ""))
            val rows = scratch.rows("SELECT acceptance_speech FROM ${scratch.table(WINNER)}")
            assertThat(rows).containsExactly(listOf(""))
        }
    }

    @Test
    @DisplayName("V45 파일이 없는 이전 마이그레이션 목록(되돌린 이전 이미지)으로도 V45가 적용된 스키마의 검증·마이그레이션이 그대로 끝난다")
    fun `V45가 없는 이전 이미지로 기동해도 검증을 지난다`(@TempDir previous: File) {
        assertThat(PreviousImageFlyway.copyMigrationsBefore(VERSION.toInt(), previous)).hasSize(VERSION.toInt() - 1)

        ScratchSchema(dataSource, SCHEMA_SUFFIX).use { scratch ->
            scratch.migrateTo(VERSION)
            val flyway = PreviousImageFlyway.of(dataSource, scratch.name, previous)

            flyway.validate()
            assertThat(flyway.migrate().migrationsExecuted).isZero()
            assertThat(flyway.info().current().version.version).isEqualTo(VERSION)
        }
    }

    private fun insertWinner(scratch: ScratchSchema, id: Long) {
        scratch.update(
            "INSERT INTO ${scratch.table("event")} (id, title, started_at, expired_at, status, thumbnail_url, " +
                "created_at, updated_at) VALUES (?, ?, ?, ?, 'WINNER_SELECTED', ?, ?, ?)",
            id, "이벤트$id", CREATED_AT, CREATED_AT.plusDays(7), "https://example.com/$id.jpg", CREATED_AT, CREATED_AT
        )
        scratch.update(
            "INSERT INTO ${scratch.table("event_participation")} (id, member_id, event_id, created_at, updated_at) " +
                "VALUES (?, NULL, ?, ?, ?)",
            id, id, CREATED_AT, CREATED_AT
        )
        scratch.update(
            "INSERT INTO ${scratch.table(WINNER)} ($WINNER_COLUMNS) VALUES (?, ?, ?, ?, ?)",
            id, id, id, CREATED_AT, UPDATED_AT
        )
    }

    private fun column(scratch: ScratchSchema): List<List<Any?>> = scratch.rows(
        "SELECT COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT FROM information_schema.COLUMNS " +
            "WHERE TABLE_SCHEMA = '${scratch.name}' AND TABLE_NAME = '$WINNER' AND COLUMN_NAME = 'acceptance_speech'"
    )

    private fun history(scratch: ScratchSchema): List<List<Any?>> = scratch.rows(
        "SELECT version, description, success FROM ${scratch.table("flyway_schema_history")} " +
            "WHERE version = '$VERSION'"
    )

    private companion object {
        const val SCHEMA_SUFFIX = "_v45"
        const val WINNER = "event_winner"
        const val VERSION = "45"
        const val WINNER_COLUMNS = "id, event_id, participation_id, created_at, updated_at"
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
        val UPDATED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 2, 10, 30)
    }
}
