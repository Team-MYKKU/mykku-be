package com.example.mykku.feed.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("feed 테이블 인덱스")
class FeedIndexTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("게시판별 최신순 조회용 (board_id, created_at, id) 인덱스가 있고 기존 board_id 단일 인덱스도 그대로 남아 있다")
    fun `게시판별 최신순 인덱스와 기존 인덱스`() {
        val indexes = feedIndexColumns()

        assertThat(indexes).containsEntry(BOARD_CREATED_AT_INDEX, listOf("board_id", "created_at", "id"))
        assertThat(indexes).containsEntry("idx_feed_board_id", listOf("board_id"))
        assertThat(indexes).containsEntry("idx_feed_member_id", listOf("member_id"))
    }

    private fun feedIndexColumns(): Map<String, List<String>> {
        return jdbcTemplate.queryForList(
            "SELECT INDEX_NAME, COLUMN_NAME FROM information_schema.STATISTICS " +
                "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'feed' ORDER BY INDEX_NAME, SEQ_IN_INDEX"
        ).groupBy({ it["INDEX_NAME"] as String }, { it["COLUMN_NAME"] as String })
    }

    companion object {
        private const val BOARD_CREATED_AT_INDEX = "idx_feed_board_id_created_at_id"
    }
}
