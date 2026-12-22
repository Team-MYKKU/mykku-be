package com.example.mykku.board.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.util.ScratchSchema
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import java.time.LocalDateTime
import javax.sql.DataSource

@DisplayName("V40 게시판 표시 순서·고정 글 마이그레이션 테스트")
class BoardOrderPinMigrationTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var dataSource: DataSource

    @Test
    @DisplayName(
        "V39 스키마에 있던 게시판은 넣은 순서와 상관없이 id 오름차순으로 display_order 1, 2, 3을 받고 고정 글은 없으며, " +
            "V40 뒤 display_order를 빼고 SQL로 넣은 게시판은 0을 받고, " +
            "고정한 글을 지우면 FK가 그 게시판의 pinned_feed_id를 NULL로 바꾸고 없는 글 ID로는 고정할 수 없다"
    )
    fun `V39에서 올리면 기존 게시판은 id 오름차순으로 1부터 매기고 빼고 넣은 게시판은 0이며 고정 글 FK는 글 삭제 때 NULL로 바꾸고 없는 글은 막는다`() {
        ScratchSchema(dataSource, SCHEMA_SUFFIX).use { scratch ->
            scratch.migrateTo("39")
            listOf(37L, 11L, 42L).forEach { insertBoard(scratch, it) }
            scratch.migrateTo("40")

            assertExistingBoardsOrderedById(scratch)
            assertBoardWithoutOrderGetsZero(scratch)
            assertPinnedFeedForeignKey(scratch)
        }
    }

    private fun assertExistingBoardsOrderedById(scratch: ScratchSchema) {
        val rows = scratch.rows("SELECT id, display_order, pinned_feed_id FROM ${scratch.table("board")} ORDER BY id")

        assertThat(rows).containsExactly(row(11L, 1, null), row(37L, 2, null), row(42L, 3, null))
    }

    private fun assertBoardWithoutOrderGetsZero(scratch: ScratchSchema) {
        insertBoard(scratch, 5L)

        assertThat(scratch.rows("SELECT id, display_order FROM ${scratch.table("board")} WHERE id = 5"))
            .containsExactly(row(5L, 0))
    }

    private fun assertPinnedFeedForeignKey(scratch: ScratchSchema) {
        val board = scratch.table("board")
        insertBoard(scratch, 1L)
        insertFeed(scratch, feedId = 100L, boardId = 1L)
        scratch.update("UPDATE $board SET pinned_feed_id = 100 WHERE id = 1")
        scratch.update("DELETE FROM ${scratch.table("feed")} WHERE id = 100")

        assertThat(scratch.rows("SELECT pinned_feed_id FROM $board WHERE id = 1")).containsExactly(row(null))
        assertThatThrownBy { scratch.update("UPDATE $board SET pinned_feed_id = 999 WHERE id = 1") }
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    private fun row(vararg values: Any?): List<Any?> = values.toList()

    private fun insertBoard(scratch: ScratchSchema, id: Long) {
        scratch.update(
            "INSERT INTO ${scratch.table("board")} (id, title, logo, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
            id, "게시판$id", "https://cdn.example.com/board/$id.png", CREATED_AT, CREATED_AT
        )
    }

    private fun insertFeed(scratch: ScratchSchema, feedId: Long, boardId: Long) {
        scratch.update(
            "INSERT INTO ${scratch.table("feed")} (id, title, content, board_id, created_at, updated_at) " +
                "VALUES (?, ?, ?, ?, ?, ?)",
            feedId, "제목", "본문", boardId, CREATED_AT, CREATED_AT
        )
    }

    private companion object {
        const val SCHEMA_SUFFIX = "_v40"
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
