package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import io.restassured.RestAssured
import io.restassured.http.ContentType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Connection
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName("어드민 일괄 삭제 동시성")
class AdminBulkDeleteFeedsConcurrencyTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    @Test
    @DisplayName("삭제 묶음이 시작된 뒤 다른 사용자가 그 글의 좋아요를 취소해도 묶음이 롤백되지 않고 글을 지운다")
    fun `묶음 도중 좋아요 취소`() {
        fillConnectionPool(3)
        val adminSession = getAdminSessionId()
        val feed = saveFeedWithCommentAndLike()

        dataSource.connection.use { blocker ->
            lockComment(blocker, feed.commentId)
            val deletion = CompletableFuture.supplyAsync { bulkDeleteStatus(adminSession, feed) }
            awaitLockWait("feed_comment")
            blocker.createStatement().use { it.executeUpdate("DELETE FROM like_feed WHERE feed_id = ${feed.feedId}") }
            blocker.commit()
            assertThat(deletion.get(30, TimeUnit.SECONDS)).isEqualTo(200)
        }

        assertThat(feedJpaRepository.existsById(feed.feedId)).isFalse()
    }

    private fun saveFeedWithCommentAndLike(): SavedFeed {
        createAndSaveBoard(title = "먼저 만든 게시판")
        val board = createAndSaveBoard(title = "동시성 게시판")
        val author = createAndSaveMember()
        val feed = feedJpaRepository.save(FeedJpaEntity(title = "글", content = "본문", board = board, member = author))
        val comment = feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "댓글", feed = feed, member = author))
        jdbcTemplate.update(
            "INSERT INTO like_feed (member_id, feed_id, created_at, updated_at) VALUES (?, ?, NOW(), NOW())",
            author.id,
            feed.id
        )
        return SavedFeed(board.id!!, feed.id!!, comment.id!!)
    }

    private fun lockComment(connection: Connection, commentId: Long) {
        connection.autoCommit = false
        connection.createStatement().use {
            it.executeQuery("SELECT id FROM feed_comment WHERE id = $commentId FOR UPDATE")
        }
    }

    private fun bulkDeleteStatus(adminSession: String, feed: SavedFeed): Int {
        return RestAssured.given()
            .sessionId(adminSession)
            .contentType(ContentType.JSON)
            .body(mapOf("feedIds" to listOf(feed.feedId)))
            .`when`()
            .post("/admin/api/v1/boards/{boardId}/feeds/bulk-delete", feed.boardId)
            .then()
            .extract().statusCode()
    }

    private fun awaitLockWait(table: String) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (waitingLocks(table) == 0) {
            check(System.nanoTime() < deadline) { "$table 행 잠금을 기다리는 삭제 요청이 10초 안에 나타나지 않았습니다" }
            Thread.sleep(20)
        }
    }

    private fun waitingLocks(table: String): Int {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM performance_schema.data_locks " +
                "WHERE OBJECT_SCHEMA = DATABASE() AND OBJECT_NAME = ? AND LOCK_STATUS = 'WAITING'",
            Int::class.java,
            table
        )!!
    }

    private data class SavedFeed(val boardId: Long, val feedId: Long, val commentId: Long)
}
