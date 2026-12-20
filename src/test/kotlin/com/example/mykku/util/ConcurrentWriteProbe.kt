package com.example.mykku.util

import org.springframework.dao.CannotAcquireLockException
import javax.sql.DataSource

class ConcurrentWriteProbe(private val dataSource: DataSource) {

    fun waitingTables(writes: Map<String, (FeedFixtureRows) -> Any>): List<String> =
        ShortLockWait(dataSource).use { connection ->
            val rows = FeedFixtureRows(connection.jdbcTemplate)
            writes.filter { (_, write) -> waitsForLock { write(rows) } }.keys.toList()
        }

    private fun waitsForLock(write: () -> Any): Boolean =
        try {
            write()
            false
        } catch (exception: CannotAcquireLockException) {
            true
        }

    companion object {
        fun neighborInserts(
            boardId: Long,
            neighbor: FeedTree,
            memberId: Long,
            contests: FeedFixtureRows.Contests
        ): Map<String, (FeedFixtureRows) -> Any> = mapOf(
            "feed" to { rows -> rows.feed(boardId, memberId) },
            "feed_comment" to { rows -> rows.comment(neighbor.feedId, neighbor.comments.root, memberId) },
            "like_feed_comment" to { rows -> rows.commentLike(neighbor.comments.sibling, memberId) },
            "like_feed" to { rows -> rows.feedLike(neighbor.feedId, memberId) },
            "feed_tag" to { rows -> rows.tag(neighbor.feedId, "추가태그") },
            "feed_image" to { rows -> rows.image(neighbor.feedId, "neighbor-extra.jpg") },
            "contest_participation" to { rows -> rows.participation(contests.awarded, neighbor.feedId, memberId) },
            "contest_winner" to { rows -> rows.winner(contests.open, neighbor.participationIds.last()) }
        )

        fun neighborChanges(boardId: Long, neighbor: FeedTree): Map<String, (FeedFixtureRows) -> Any> = mapOf(
            "board" to { rows -> rows.execute("UPDATE board SET title = '바뀐 제목' WHERE id = ?", boardId) },
            "feed" to { rows -> rows.execute("UPDATE feed SET title = '바뀐 글' WHERE id = ?", neighbor.feedId) },
            "feed_comment" to { rows -> rows.execute(CHANGE_COMMENT, neighbor.comments.sibling) },
            "like_feed_comment" to { rows -> rows.deleteRow("like_feed_comment", neighbor.commentLikeIds.last()) },
            "like_feed" to { rows -> rows.deleteRow("like_feed", neighbor.feedLikeIds.last()) },
            "feed_tag" to { rows -> rows.deleteRow("feed_tag", neighbor.tagIds.last()) },
            "feed_image" to { rows -> rows.deleteRow("feed_image", neighbor.images.last().id) },
            "contest_winner" to { rows -> rows.deleteRow("contest_winner", neighbor.winnerIds.single()) },
            "contest_participation" to { rows -> rows.deleteRow(PARTICIPATION, neighbor.participationIds.last()) }
        )

        private const val CHANGE_COMMENT = "UPDATE feed_comment SET content = '바뀐 댓글' WHERE id = ?"
        private const val PARTICIPATION = "contest_participation"
    }
}
