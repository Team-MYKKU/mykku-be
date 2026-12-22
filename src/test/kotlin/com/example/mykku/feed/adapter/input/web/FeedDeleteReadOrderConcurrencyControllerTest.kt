package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.FeedTree
import com.example.mykku.util.LockWaits
import com.example.mykku.util.RowLockBlocker
import com.example.mykku.util.SqlShapes
import com.example.mykku.util.TableSnapshot
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName(
    "피드 삭제가 행을 읽는 시점 기준 - 댓글·이미지·댓글 좋아요는 첫 쓰기 전에, 좋아요·수상·참여·태그는 댓글 삭제 뒤 " +
        "좋아요 삭제 전에 읽어, 그 사이 다른 트랜잭션의 쓰기에 대한 응답이 지금과 같다 (P39-② 교차 리뷰). 앱·어드민 삭제 " +
        "모두 피드 행을 먼저 잠가 그 피드의 답글·수정은 삭제를 기다린다 (BUG-20, 어드민 경로는 PB6 교차 리뷰)"
)
class FeedDeleteReadOrderConcurrencyControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private val rows: FeedFixtureRows by lazy { FeedFixtureRows(jdbcTemplate) }
    private lateinit var members: FeedFixtureRows.Members
    private lateinit var contests: FeedFixtureRows.Contests
    private var boardId = 0L
    private lateinit var adminSession: String

    @BeforeEach
    fun setUp() {
        fillConnectionPool(POOL_CONNECTIONS)
        adminSession = getAdminSessionId()
        val author = createAndSaveMember(memberId = "orderauthor", email = "author@example.com", socialId = "author")
        val liker = createAndSaveMember(memberId = "orderliker", email = "liker@example.com", socialId = "liker")
        members = FeedFixtureRows.Members(author.id, liker.id)
        boardId = requirePersistedId(createAndSaveBoard(title = "읽기 순서 게시판").id, "BoardJpaEntity")
        contests = rows.contests()
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(DeletePath::class, names = ["ADMIN", "BULK"])
    @DisplayName(
        "어드민 삭제가 피드 행을 먼저 잠그고 댓글 좋아요 삭제를 기다리는 동안 지울 댓글에 단 답글은 부모 댓글 잠금과 교착해 " +
            "409 C301이고 삭제는 200으로 모든 행을 지운다(앱 삭제와 같다, FeedSameFeedLockControllerTest. 교차 리뷰 전에는 " +
            "답글이 커밋되고 삭제가 409 C302였다)"
    )
    fun `댓글 좋아요 삭제 대기 중 새 답글`(path: DeletePath) {
        val tree = rows.tree(boardId, members, contests, "reply")
        val before = TableSnapshot.take(jdbcTemplate)

        val (response, reply) = deleteWhileRequested(path, tree, "like_feed_comment", tree.commentLikeIds.first()) {
            reply(tree.feedId, tree.comments.sibling)
        }

        assertThat(response.statusCode).isEqualTo(200)
        ErrorResponseBytes.assertExact(reply, CommonErrorCode.RESOURCE_LOCK_CONFLICT)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(tree.rowIds()))
        assertThat(cleanupCalls()).containsExactly(tree.imageUrls)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(DeletePath::class, names = ["ADMIN", "BULK"])
    @DisplayName(
        "어드민 삭제가 피드 행을 먼저 잠그고 좋아요 삭제를 기다리는 동안 작성자가 태그를 바꾸면 수정은 삭제를 기다린 뒤 " +
            "404 FD001이고 삭제는 200으로 모든 행을 지운다(앱 삭제와 같다, FeedSameFeedLockControllerTest. 교차 리뷰 전에는 " +
            "수정 200·삭제 500 C402였다)"
    )
    fun `좋아요 삭제 대기 중 태그 교체`(path: DeletePath) {
        val tree = rows.tree(boardId, members, contests, "tags")
        val before = TableSnapshot.take(jdbcTemplate)

        val (response, edited) = deleteWhileRequested(path, tree, "like_feed", tree.feedLikeIds.first()) {
            replaceTags(tree.feedId)
        }

        assertThat(response.statusCode).isEqualTo(200)
        ErrorResponseBytes.assertExact(edited, FeedErrorCode.FEED_NOT_FOUND)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(tree.rowIds()))
        assertThat(tagTitles(tree.feedId)).isEmpty()
        assertThat(cleanupCalls()).containsExactly(tree.imageUrls)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(DeletePath::class)
    @DisplayName(
        "좋아요 삭제가 잠금을 기다리는 동안 그 글의 수상 기록이 지워지면, 수상은 그 전에 읽었으므로 수상 삭제가 0행이라 " +
            "500 C402로 전부 롤백된다"
    )
    fun `좋아요 삭제 대기 중 수상 삭제`(path: DeletePath) {
        val tree = rows.tree(boardId, members, contests, "winner")
        val before = TableSnapshot.take(jdbcTemplate)

        val (response, _) = deleteWhileWaiting(path, tree, "like_feed", tree.feedLikeIds.first()) {
            rows.deleteRow("contest_winner", tree.winnerIds.single())
        }

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INTERNAL_SERVER_ERROR)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows("contest_winner", tree.winnerIds))
        assertThat(cleanupCalls()).isEmpty()
    }

    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("pathsAndLaterReadTables")
    @DisplayName(
        "댓글 삭제가 잠금을 기다리는 동안 좋아요·태그·수상 한 행이 지워지면, 그 표는 댓글 삭제 뒤에 읽으므로 " +
            "READ COMMITTED 일괄 삭제는 그 행 없이 200으로 지우고, REPEATABLE READ 경로는 읽은 행이 0행이라 500 C402다. " +
            "좋아요는 취소된 행이 없어도 지우므로 모든 경로가 200이다(BUG-25)"
    )
    fun `댓글 삭제 대기 중 나중에 읽는 행 삭제`(path: DeletePath, table: String) {
        val tree = rows.tree(boardId, members, contests, "later")
        val deletedId = laterReadRow(tree, table)
        val before = TableSnapshot.take(jdbcTemplate)

        val (response, _) = deleteWhileWaiting(path, tree, "feed_comment", tree.comments.sibling) {
            rows.deleteRow(table, deletedId)
        }

        if (path == DeletePath.BULK || table == "like_feed") return assertDeletedAll(response, tree, before)
        ErrorResponseBytes.assertExact(response, CommonErrorCode.INTERNAL_SERVER_ERROR)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(table, listOf(deletedId)))
        assertThat(cleanupCalls()).isEmpty()
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(DeletePath::class)
    @DisplayName(
        "댓글이 1,000개를 넘어도 댓글 좋아요를 SELECT 한 문장으로 읽고 모두 지워 200이다(한 시점에 읽은 집합으로 삭제)"
    )
    fun `댓글 1000개 초과`(path: DeletePath) {
        val tree = rows.tree(boardId, members, contests, "many")
        val extra = rows.manyCommentsWithLikes(tree.feedId, members.author, EXTRA_COMMENTS)
        val before = TableSnapshot.take(jdbcTemplate)

        val sqls = SqlShapes.capture { assertThat(delete(path, tree.feedId).statusCode).isEqualTo(200) }

        assertThat(SqlShapes.shapes(sqls).count { it == "select like_feed_comment" }).isEqualTo(1)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(tree.rowIds()).withoutRows(extra))
    }

    private fun <T> deleteWhileWaiting(
        path: DeletePath,
        tree: FeedTree,
        table: String,
        lockedId: Long,
        write: () -> T
    ): Pair<Response, T> = RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
        blocker.lock(table, lockedId)
        val deletion = CompletableFuture.supplyAsync { delete(path, tree.feedId) }
        blocker.awaitWaiting(table)
        val written = write()
        blocker.commit()
        deletion.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to written
    }

    private fun deleteWhileRequested(
        path: DeletePath,
        tree: FeedTree,
        table: String,
        lockedId: Long,
        request: () -> Response
    ): Pair<Response, Response> = RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
        blocker.lock(table, lockedId)
        val deletion = CompletableFuture.supplyAsync { delete(path, tree.feedId) }
        blocker.awaitWaiting(table)
        val requested = CompletableFuture.supplyAsync(request)
        LockWaits(jdbcTemplate).awaitRowLockWaitsOrDone(BOTH_WAITING, requested)
        assertThat(requested.isDone).isFalse()
        blocker.commit()
        deletion.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to requested.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    private fun reply(feedId: Long, parentId: Long): Response =
        RestAssured.given().headers(createAuthHeaders(members.liker)).contentType(ContentType.JSON)
            .body("""{"content":"삭제 중 답글","parentCommentId":$parentId}""")
            .post("/api/v1/feeds/{feedId}/comments", feedId)

    private fun assertDeletedAll(response: Response, tree: FeedTree, before: TableSnapshot) {
        assertThat(response.statusCode).isEqualTo(200)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(tree.rowIds()))
        assertThat(cleanupCalls()).containsExactly(tree.imageUrls)
    }

    private fun laterReadRow(tree: FeedTree, table: String): Long = when (table) {
        "like_feed" -> tree.feedLikeIds.last()
        "feed_tag" -> tree.tagIds.last()
        "contest_winner" -> tree.winnerIds.single()
        else -> error("나중에 읽는 표가 아닙니다: $table")
    }

    private fun replaceTags(feedId: Long): Response =
        RestAssured.given().headers(createAuthHeaders(members.author))
            .contentType(ContentType.MULTIPART)
            .multiPart(
                MultiPartSpecBuilder("""{"tags":["$NEW_TAG"]}""").controlName("request")
                    .mimeType(MediaType.APPLICATION_JSON_VALUE).charset(Charsets.UTF_8).build()
            )
            .patch("/api/v1/feeds/{feedId}", feedId)

    private fun tagTitles(feedId: Long): List<String> =
        jdbcTemplate.queryForList(TAG_TITLES, String::class.java, feedId).filterNotNull()

    private fun delete(path: DeletePath, feedId: Long): Response = when (path) {
        DeletePath.USER -> RestAssured.given().headers(createAuthHeaders(members.author)).delete(USER_PATH, feedId)
        DeletePath.ADMIN -> RestAssured.given().sessionId(adminSession).delete(ADMIN_PATH, feedId)
        DeletePath.BULK -> RestAssured.given().sessionId(adminSession).contentType(ContentType.JSON)
            .body(mapOf("feedIds" to listOf(feedId)))
            .post(BULK_PATH, boardId)
    }

    private fun cleanupCalls(): List<List<String>> {
        awaitImageCleanup()
        return testImageUploadService.deleteAllCalls.map { it.urls }
    }

    enum class DeletePath { USER, ADMIN, BULK }

    companion object {
        private const val USER_PATH = "/api/v1/feeds/{feedId}"
        private const val ADMIN_PATH = "/admin/api/v1/feeds/{feedId}"
        private const val BULK_PATH = "/admin/api/v1/boards/{boardId}/feeds/bulk-delete"
        private const val POOL_CONNECTIONS = 5
        private const val BOTH_WAITING = 2
        private const val TIMEOUT_SECONDS = 30L
        private const val EXTRA_COMMENTS = 1_001
        private const val NEW_TAG = "바뀐태그"
        private const val TAG_TITLES = "SELECT title FROM feed_tag WHERE feed_id = ?"
        private val LATER_READ_TABLES = listOf("like_feed", "feed_tag", "contest_winner")

        @JvmStatic
        fun pathsAndLaterReadTables(): List<Arguments> =
            DeletePath.entries.flatMap { path -> LATER_READ_TABLES.map { Arguments.of(path, it) } }
    }
}
