package com.example.mykku.like.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.like.exception.LikeErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.FeedTree
import com.example.mykku.util.LockWaits
import com.example.mykku.util.RowLockBlocker
import com.example.mykku.util.SqlShapes
import com.example.mykku.util.TableSnapshot
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName(
    "좋아요·즐겨찾기 취소는 (회원, 대상) 한 문장 DELETE로 지워 겹친 취소·등록·삭제가 차례로 보낸 결과다 " +
        "(BUG-25, 0행이면 기존 404 LK001~LK004)"
)
class LikeCancelConcurrencyControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private val rows: FeedFixtureRows by lazy { FeedFixtureRows(jdbcTemplate) }
    private val lockWaits: LockWaits by lazy { LockWaits(jdbcTemplate) }
    private lateinit var members: FeedFixtureRows.Members
    private var boardId = 0L
    private lateinit var adminSession: String

    @BeforeEach
    fun setUp() {
        lockWaits.requirePerformanceSchema()
        fillConnectionPool(POOL_CONNECTIONS)
        adminSession = getAdminSessionId()
        val author = createAndSaveMember(memberId = "cancelauthor", email = "author@example.com", socialId = "author")
        val liker = createAndSaveMember(memberId = "cancelliker", email = "liker@example.com", socialId = "liker")
        members = FeedFixtureRows.Members(author.id, liker.id)
        boardId = requirePersistedId(createAndSaveBoard(title = "취소 게시판").id, "BoardJpaEntity")
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Target::class)
    fun `같은 회원의 같은 대상 취소 두 건이 겹치면 하나는 200, 늦은 쪽은 차례로 보낸 두 번째처럼 404다`(target: Target) {
        val targetId = targetOf(target)
        val likeId = insertLike(target, targetId)

        val responses = cancelTwiceBehindRowLock(target, targetId, likeId)

        assertThat(responses.map { it.statusCode }).containsExactlyInAnyOrder(OK, NOT_FOUND)
        ErrorResponseBytes.assertExact(responses.single { it.statusCode == NOT_FOUND }, target.notLiked)
        assertThat(likeCount(target, targetId)).isZero()
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Target::class)
    fun `같은 회원의 등록이 커밋되기 전에 들어온 취소는 그 커밋을 기다려 200이고 좋아요가 남지 않는다`(target: Target) {
        val targetId = targetOf(target)

        val response = RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.insert(insertLikeSql(target), members.liker, targetId)
            val cancellation = CompletableFuture.supplyAsync { cancel(target, targetId) }
            lockWaits.awaitRowLockWaitsOrDone(1, cancellation)
            blocker.commit()
            cancellation.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

        assertThat(response.statusCode).isEqualTo(OK)
        assertThat(likeCount(target, targetId)).isZero()
    }

    @Test
    fun `피드 삭제가 먼저 지운 좋아요의 취소는 삭제 커밋을 기다려 404 LK002이고 삭제는 200이다`() {
        val tree = rows.tree(boardId, members, contests(), "deletefirst")

        val (deleted, cancelled) = RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("feed_tag", tree.tagIds.first())
            val deletion = CompletableFuture.supplyAsync { deleteFeed(DeletePath.USER, tree.feedId) }
            blocker.awaitWaiting("feed_tag")
            val cancellation = CompletableFuture.supplyAsync { cancel(Target.FEED, tree.feedId) }
            lockWaits.awaitRowLockWaitsOrDone(BOTH_WAITING, cancellation)
            blocker.commit()
            deletion.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to cancellation.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

        assertThat(deleted.statusCode).isEqualTo(OK)
        ErrorResponseBytes.assertExact(cancelled, LikeErrorCode.LIKE_FEED_NOT_FOUND)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(DeletePath::class)
    fun `피드 삭제가 읽은 좋아요·댓글 좋아요를 다른 요청이 먼저 취소하면 삭제는 200이고 나머지 행을 모두 지운다`(path: DeletePath) {
        listOf("like_feed", "like_feed_comment").forEach { table ->
            val tree = rows.tree(boardId, members, contests(), "${path.ordinal}${table.length}")
            val cancelled = cancelledRow(tree, table)
            val before = TableSnapshot.take(jdbcTemplate)

            val response = deleteWhileLikeCancelled(table, cancelled) { deleteFeed(path, tree.feedId) }

            assertThat(response.statusCode).`as`(table).isEqualTo(OK)
            TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(tree.rowIds()))
            assertThat(cleanupCalls().last()).containsExactlyInAnyOrderElementsOf(tree.imageUrls)
        }
    }

    @Test
    fun `어드민 댓글 삭제가 읽은 댓글 좋아요를 다른 요청이 먼저 취소하면 어드민 삭제는 200이다`() {
        val tree = rows.tree(boardId, members, contests(), "admincomment")
        val rootLike = tree.commentLikeIds.first()

        val response = deleteWhileLikeCancelled("like_feed_comment", rootLike) {
            RestAssured.given().sessionId(adminSession).delete(ADMIN_COMMENT_PATH, tree.comments.root)
        }

        assertThat(response.statusCode).isEqualTo(OK)
        assertThat(count("SELECT COUNT(*) FROM feed_comment WHERE id = ?", tree.comments.root)).isZero()
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Target::class)
    fun `취소는 DELETE 한 문장이고 미좋아요 취소도 DELETE 0행으로 404다`(target: Target) {
        val targetId = targetOf(target)
        insertLike(target, targetId)

        val liked = SqlShapes.captureOnRequestThreads { assertThat(cancel(target, targetId).statusCode).isEqualTo(OK) }
        val notLiked = SqlShapes.captureOnRequestThreads {
            ErrorResponseBytes.assertExact(cancel(target, targetId), target.notLiked)
        }

        listOf(liked, notLiked).forEach { sql ->
            assertThat(SqlShapes.shapes(sql)).containsExactly("select member", "delete ${target.table}")
        }
    }

    private fun cancelTwiceBehindRowLock(target: Target, targetId: Long, likeId: Long): List<Response> =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock(target.table, likeId)
            val first = CompletableFuture.supplyAsync { cancel(target, targetId) }
            blocker.awaitWaiting(target.table)
            val second = CompletableFuture.supplyAsync { cancel(target, targetId) }
            lockWaits.awaitRowLockWaitsOrDone(BOTH_WAITING, second)
            blocker.commit()
            listOf(first, second).map { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
        }

    private fun deleteWhileLikeCancelled(table: String, likeId: Long, delete: () -> Response): Response =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock(table, likeId)
            val deletion = CompletableFuture.supplyAsync(delete)
            blocker.awaitWaiting(table)
            blocker.deleteAndCommit(table, likeId)
            deletion.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

    private fun cancelledRow(tree: FeedTree, table: String): Long =
        if (table == "like_feed") tree.feedLikeIds.last() else tree.commentLikeIds.first()

    private fun targetOf(target: Target): Long = when (target) {
        Target.BOARD -> boardId
        Target.FEED -> rows.feed(boardId, members.author)
        Target.FEED_COMMENT -> rows.comment(rows.feed(boardId, members.author), null, members.author)
        Target.DAILY_MESSAGE_COMMENT ->
            insert(INSERT_DAILY_MESSAGE_COMMENT, insert(INSERT_DAILY_MESSAGE), members.author)
    }

    private fun insertLike(target: Target, targetId: Long): Long =
        insert(insertLikeSql(target), members.liker, targetId)

    private fun insertLikeSql(target: Target): String = "INSERT INTO ${target.table} " +
        "(member_id, ${target.column}, created_at, updated_at) VALUES (?, ?, NOW(6), NOW(6))"

    private fun likeCount(target: Target, targetId: Long): Int =
        count("SELECT COUNT(*) FROM ${target.table} WHERE ${target.column} = ?", targetId)

    private fun count(sql: String, id: Long): Int = jdbcTemplate.queryForObject(sql, Int::class.java, id) ?: 0

    private fun cleanupCalls(): List<List<String>> {
        awaitImageCleanup()
        return testImageUploadService.deleteAllCalls.map { it.urls }
    }

    private fun insert(sql: String, vararg args: Any): Long = RowLockBlocker(dataSource, jdbcTemplate).use {
        it.insert(sql, *args).also { _ -> it.commit() }
    }

    private fun contests(): FeedFixtureRows.Contests = rows.contests()

    private fun cancel(target: Target, targetId: Long): Response =
        RestAssured.given().headers(createAuthHeaders(members.liker)).delete(target.path, targetId)

    private fun deleteFeed(path: DeletePath, feedId: Long): Response = when (path) {
        DeletePath.USER -> RestAssured.given().headers(createAuthHeaders(members.author)).delete(FEED_PATH, feedId)
        DeletePath.ADMIN -> RestAssured.given().sessionId(adminSession).delete(ADMIN_FEED_PATH, feedId)
        DeletePath.BULK -> RestAssured.given().sessionId(adminSession).contentType(ContentType.JSON)
            .body(mapOf("feedIds" to listOf(feedId))).post(BULK_PATH, boardId)
    }

    enum class Target(val table: String, val column: String, val path: String, val notLiked: DomainErrorCode) {
        BOARD("like_board", "board_id", "/api/v1/likes/boards/{id}", LikeErrorCode.LIKE_BOARD_NOT_FOUND),
        FEED("like_feed", "feed_id", "/api/v1/likes/feeds/{id}", LikeErrorCode.LIKE_FEED_NOT_FOUND),
        FEED_COMMENT(
            "like_feed_comment", "feed_comment_id", "/api/v1/likes/feed-comments/{id}",
            LikeErrorCode.LIKE_FEED_COMMENT_NOT_FOUND
        ),
        DAILY_MESSAGE_COMMENT(
            "like_daily_message_comment", "daily_message_comment_id", "/api/v1/likes/daily-message-comments/{id}",
            LikeErrorCode.LIKE_DAILY_MESSAGE_COMMENT_NOT_FOUND
        )
    }

    enum class DeletePath { USER, ADMIN, BULK }

    private companion object {
        const val OK = 200
        const val NOT_FOUND = 404
        const val POOL_CONNECTIONS = 5
        const val BOTH_WAITING = 2
        const val TIMEOUT_SECONDS = 30L
        const val FEED_PATH = "/api/v1/feeds/{feedId}"
        const val ADMIN_FEED_PATH = "/admin/api/v1/feeds/{feedId}"
        const val ADMIN_COMMENT_PATH = "/admin/api/v1/feed-comments/{commentId}"
        const val BULK_PATH = "/admin/api/v1/boards/{boardId}/feeds/bulk-delete"
        val INSERT_DAILY_MESSAGE = "INSERT INTO daily_message (title, content, date, created_at, updated_at) " +
            "VALUES ('덕담', '내용', '${LocalDate.of(2026, 1, 15)}', NOW(6), NOW(6))"
        const val INSERT_DAILY_MESSAGE_COMMENT = "INSERT INTO daily_message_comment (content, like_count, " +
            "daily_message_id, member_id, created_at, updated_at) VALUES ('댓글', 0, ?, ?, NOW(6), NOW(6))"
    }
}
