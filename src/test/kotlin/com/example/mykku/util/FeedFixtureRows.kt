package com.example.mykku.util

import org.springframework.jdbc.core.ArgumentPreparedStatementSetter
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.support.GeneratedKeyHolder
import java.sql.Statement

class FeedFixtureRows(private val jdbcTemplate: JdbcTemplate) {

    fun tree(boardId: Long, members: Members, contests: Contests, name: String): FeedTree {
        val feedId = feed(boardId, members.author)
        val comments = comments(feedId, members)
        val participations = participations(feedId, members.author, contests)
        return FeedTree(
            feedId = feedId,
            comments = comments,
            commentLikeIds = commentLikes(comments, members),
            feedLikeIds = listOf(feedLike(feedId, members.author), feedLike(feedId, members.liker)),
            tagIds = listOf(tag(feedId, "${name}태그1"), tag(feedId, "${name}태그2")),
            images = listOf(image(feedId, "$name-1.jpg"), image(feedId, "$name-2.jpg")),
            participationIds = participations,
            winnerIds = listOf(winner(contests.awarded, participations.first()))
        )
    }

    fun contests(): Contests = Contests(awarded = contest("수상 콘테스트"), open = contest("진행 콘테스트"))

    fun feed(boardId: Long, memberId: Long?): Long = insert(FEED, boardId, memberId)

    fun comment(feedId: Long, parentId: Long?, memberId: Long?): Long = insert(COMMENT, feedId, parentId, memberId)

    fun commentLike(commentId: Long, memberId: Long): Long = insert(COMMENT_LIKE, memberId, commentId)

    fun feedLike(feedId: Long, memberId: Long): Long = insert(FEED_LIKE, memberId, feedId)

    fun tag(feedId: Long, title: String): Long = insert(TAG, feedId, title)

    fun image(feedId: Long, name: String): Image {
        val url = "$IMAGE_BASE/$name"
        return Image(insert(IMAGE, url, feedId), url)
    }

    fun contest(title: String): Long = insert(CONTEST, title)

    fun participation(contestId: Long, feedId: Long, memberId: Long?): Long =
        insert(PARTICIPATION, memberId, contestId, feedId)

    fun winner(contestId: Long, participationId: Long): Long = insert(WINNER, contestId, participationId)

    fun boardLike(boardId: Long, memberId: Long): Long = insert(BOARD_LIKE, memberId, boardId)

    fun feedNotification(receiverId: Long, feedId: Long): Long = insert(NOTIFICATION, receiverId, receiverId, feedId)

    fun report(reporterId: Long, targetType: String, targetId: Long): Long =
        insert(REPORT, reporterId, targetType, targetId)

    fun pin(boardId: Long, feedId: Long) {
        jdbcTemplate.update("UPDATE board SET pinned_feed_id = ? WHERE id = ?", feedId, boardId)
    }

    fun extraChildren(tree: FeedTree, memberIds: List<Long>): Map<String, List<Long>> {
        val rows = memberIds.mapIndexed { index, memberId ->
            listOf(
                commentLike(tree.comments.sibling, memberId),
                feedLike(tree.feedId, memberId),
                tag(tree.feedId, "추가$index"),
                image(tree.feedId, "extra-${tree.feedId}-$index.jpg").id
            )
        }
        return EXTRA_TABLES.withIndex().associate { (column, table) -> table to rows.map { it[column] } }
    }

    fun execute(sql: String, vararg args: Any?): Int = jdbcTemplate.update(sql, *args)

    fun manyCommentsWithLikes(feedId: Long, memberId: Long, count: Int): Map<String, List<Long>> {
        jdbcTemplate.batchUpdate(MANY_COMMENT, (1..count).map { arrayOf<Any>(feedId, memberId) })
        jdbcTemplate.update(LIKE_MANY_COMMENTS, memberId, feedId)
        return mapOf(
            "feed_comment" to ids(MANY_COMMENT_IDS, feedId),
            "like_feed_comment" to ids(MANY_COMMENT_LIKE_IDS, feedId)
        )
    }

    fun commentLink(commentId: Long): CommentLink? = jdbcTemplate.query(
        "SELECT feed_id, parent_comment_id FROM feed_comment WHERE id = ?",
        { row, _ -> CommentLink(row.getLong(1), row.getObject(2, java.lang.Long::class.java)?.toLong()) },
        commentId
    ).singleOrNull()

    fun deleteRow(table: String, id: Long): Int = jdbcTemplate.update("DELETE FROM `$table` WHERE id = ?", id)

    private fun comments(feedId: Long, members: Members): FeedTree.Comments {
        val root = comment(feedId, null, members.author)
        val reply = comment(feedId, root, members.liker)
        val nested = comment(feedId, reply, members.author)
        return FeedTree.Comments(root, reply, nested, sibling = comment(feedId, null, members.liker))
    }

    private fun participations(feedId: Long, memberId: Long, contests: Contests): List<Long> = listOf(
        participation(contests.awarded, feedId, memberId),
        participation(contests.open, feedId, memberId)
    )

    private fun commentLikes(comments: FeedTree.Comments, members: Members): List<Long> = listOf(
        commentLike(comments.root, members.liker),
        commentLike(comments.reply, members.author),
        commentLike(comments.nested, members.liker)
    )

    private fun ids(sql: String, feedId: Long): List<Long> =
        jdbcTemplate.queryForList(sql, Long::class.java, feedId).filterNotNull()

    private fun insert(sql: String, vararg args: Any?): Long {
        val keys = GeneratedKeyHolder()
        jdbcTemplate.update({ connection ->
            connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)
                .apply { ArgumentPreparedStatementSetter(args).setValues(this) }
        }, keys)
        return checkNotNull(keys.key).toLong()
    }

    data class Members(val author: Long, val liker: Long)

    data class Contests(val awarded: Long, val open: Long)

    data class Image(val id: Long, val url: String)

    data class CommentLink(val feedId: Long, val parentId: Long?)

    private companion object {
        val EXTRA_TABLES = listOf("like_feed_comment", "like_feed", "feed_tag", "feed_image")
        const val MANY_CONTENT = "대량 댓글"
        const val MANY_COMMENT = "INSERT INTO feed_comment (content, like_count, feed_id, parent_comment_id, " +
            "member_id, created_at, updated_at) VALUES ('$MANY_CONTENT', 0, ?, NULL, ?, NOW(6), NOW(6))"
        const val LIKE_MANY_COMMENTS = "INSERT INTO like_feed_comment (member_id, feed_comment_id, created_at, " +
            "updated_at) SELECT ?, id, NOW(6), NOW(6) FROM feed_comment WHERE feed_id = ? AND content = '$MANY_CONTENT'"
        const val MANY_COMMENT_IDS = "SELECT id FROM feed_comment WHERE feed_id = ? AND content = '$MANY_CONTENT'"
        const val MANY_COMMENT_LIKE_IDS = "SELECT l.id FROM like_feed_comment l JOIN feed_comment c " +
            "ON c.id = l.feed_comment_id WHERE c.feed_id = ? AND c.content = '$MANY_CONTENT'"
        const val IMAGE_BASE = "https://test-bucket.s3.amazonaws.com/feed-images"
        const val TIMES = "NOW(6), NOW(6)"
        const val FEED = "INSERT INTO feed (title, content, like_count, comment_count, board_id, member_id, " +
            "created_at, updated_at) VALUES ('글', '내용', 0, 0, ?, ?, $TIMES)"
        const val COMMENT = "INSERT INTO feed_comment (content, like_count, feed_id, parent_comment_id, member_id, " +
            "created_at, updated_at) VALUES ('댓글', 0, ?, ?, ?, $TIMES)"
        const val COMMENT_LIKE = "INSERT INTO like_feed_comment (member_id, feed_comment_id, created_at, updated_at) " +
            "VALUES (?, ?, $TIMES)"
        const val FEED_LIKE = "INSERT INTO like_feed (member_id, feed_id, created_at, updated_at) VALUES (?, ?, $TIMES)"
        const val TAG = "INSERT INTO feed_tag (feed_id, title, created_at, updated_at) VALUES (?, ?, $TIMES)"
        const val IMAGE = "INSERT INTO feed_image (url, width, height, feed_id, created_at, updated_at) " +
            "VALUES (?, 10, 10, ?, $TIMES)"
        const val CONTEST = "INSERT INTO contest (title, expired_at, created_at, updated_at, status, started_at, " +
            "thumbnail_url) VALUES (?, '2026-11-30 00:00:00', $TIMES, 'WINNER_SELECTED', '2026-11-01 00:00:00', " +
            "'https://example.com/thumbnail.jpg')"
        const val PARTICIPATION = "INSERT INTO contest_participation (member_id, contest_id, feed_id, created_at, " +
            "updated_at) VALUES (?, ?, ?, $TIMES)"
        const val WINNER = "INSERT INTO contest_winner (winner_rank, description, acceptance_speech, contest_id, " +
            "participation_id, created_at, updated_at) VALUES (1, '대상', '소감', ?, ?, $TIMES)"
        const val BOARD_LIKE = "INSERT INTO like_board (member_id, board_id, created_at, updated_at) " +
            "VALUES (?, ?, $TIMES)"
        const val NOTIFICATION = "INSERT INTO notification (type, sender_id, receiver_id, content, is_read, " +
            "related_resource_id, related_resource_type, created_at, updated_at) " +
            "VALUES ('FEED_LIKE', ?, ?, '알림', false, ?, 'FEED', $TIMES)"
        const val REPORT = "INSERT INTO report (reporter_id, target_type, target_id, reason, status, created_at, " +
            "updated_at) VALUES (?, ?, ?, 'SPAM', 'PENDING', $TIMES)"
    }
}

data class FeedTree(
    val feedId: Long,
    val comments: Comments,
    val commentLikeIds: List<Long>,
    val feedLikeIds: List<Long>,
    val tagIds: List<Long>,
    val images: List<FeedFixtureRows.Image>,
    val participationIds: List<Long>,
    val winnerIds: List<Long>
) {
    val imageUrls: List<String> get() = images.map { it.url }

    fun rowIds(): Map<String, List<Long>> = mapOf(
        "feed" to listOf(feedId),
        "feed_comment" to comments.ids,
        "like_feed_comment" to commentLikeIds,
        "like_feed" to feedLikeIds,
        "feed_tag" to tagIds,
        "feed_image" to images.map { it.id },
        "contest_participation" to participationIds,
        "contest_winner" to winnerIds
    )

    data class Comments(val root: Long, val reply: Long, val nested: Long, val sibling: Long) {
        val ids: List<Long> get() = listOf(root, reply, nested, sibling)
    }
}
