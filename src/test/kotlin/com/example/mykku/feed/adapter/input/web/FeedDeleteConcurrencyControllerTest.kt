package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.FeedTree
import com.example.mykku.util.RowLockBlocker
import com.example.mykku.util.ConcurrentWriteProbe
import com.example.mykku.util.TableSnapshot
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName(
    "피드 삭제 경합 기준 - 읽은 행을 다른 트랜잭션이 지우면 500 C402·전체 롤백·이미지 정리 없음, " +
        "읽은 뒤 새 좋아요는 200, 같은 피드 삭제 겹침은 한쪽 500 C402 (P39-② MAINT-43)"
)
class FeedDeleteConcurrencyControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private val rows: FeedFixtureRows by lazy { FeedFixtureRows(jdbcTemplate) }
    private lateinit var members: FeedFixtureRows.Members
    private lateinit var contests: FeedFixtureRows.Contests
    private var boardId = 0L
    private var otherBoardId = 0L
    private lateinit var adminSession: String

    @BeforeEach
    fun setUp() {
        fillConnectionPool(POOL_CONNECTIONS)
        adminSession = getAdminSessionId()
        val author = createAndSaveMember(memberId = "raceauthor", email = "author@example.com", socialId = "author")
        val liker = createAndSaveMember(memberId = "raceliker", email = "liker@example.com", socialId = "liker")
        members = FeedFixtureRows.Members(author.id, liker.id)
        otherBoardId = requirePersistedId(createAndSaveBoard(title = "다른 게시판").id, "BoardJpaEntity")
        boardId = requirePersistedId(createAndSaveBoard(title = "경합 게시판").id, "BoardJpaEntity")
        contests = rows.contests()
    }

    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("pathsAndTables")
    @DisplayName("삭제가 읽은 자식 행을 다른 트랜잭션이 지우고 커밋하면 500 C402 바이트이고, 그 행 말고는 모두 남으며 이미지 정리를 하지 않는다")
    fun `읽은 행이 사라지면 C402`(path: DeletePath, table: String) {
        val tree = rows.tree(boardId, members, contests, "race")
        val lockedId = rowToRace(tree, table)
        val before = TableSnapshot.take(jdbcTemplate)

        val response = RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock(table, lockedId)
            val deletion = CompletableFuture.supplyAsync { delete(path, tree.feedId) }
            blocker.awaitWaiting(table)
            blocker.deleteAndCommit(table, lockedId)
            deletion.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INTERNAL_SERVER_ERROR)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(table, listOf(lockedId)))
        assertThat(cleanupCalls()).isEmpty()
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(DeletePath::class)
    @DisplayName(
        "삭제가 이미지를 읽고 댓글을 지우며 기다리는 동안 다른 트랜잭션이 그 이미지 하나를 지우고 커밋하면 " +
            "결과(응답 바이트·남는 행·이미지 정리)가 지금과 같다"
    )
    fun `읽은 이미지가 댓글 삭제 중에 사라질 때`(path: DeletePath) {
        val tree = rows.tree(boardId, members, contests, "race")
        val before = TableSnapshot.take(jdbcTemplate)

        val response = RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("feed_comment", tree.comments.sibling)
            val deletion = CompletableFuture.supplyAsync { delete(path, tree.feedId) }
            blocker.awaitWaiting("feed_comment")
            jdbcTemplate.update("DELETE FROM feed_image WHERE id = ?", tree.images.first().id)
            blocker.commit()
            deletion.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INTERNAL_SERVER_ERROR)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows("feed_image", listOf(tree.images.first().id)))
        assertThat(cleanupCalls()).isEmpty()
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(DeletePath::class)
    @DisplayName("삭제가 좋아요를 읽고 지운 뒤 다른 회원의 새 좋아요가 커밋되면 200이고, 그 좋아요도 피드 삭제의 DB CASCADE로 함께 지워진다")
    fun `읽은 뒤 새 좋아요는 200`(path: DeletePath) {
        val newcomer = createAndSaveMember(memberId = "racenew", email = "new@example.com", socialId = "new")
        val tree = rows.tree(boardId, members, contests, "race")
        val before = TableSnapshot.take(jdbcTemplate)

        val response = deleteWhileLiked(path, tree, newcomer.id)

        assertThat(response.statusCode).isEqualTo(200)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(tree.rowIds()))
        assertThat(cleanupCalls()).containsExactly(tree.imageUrls)
    }

    @Test
    @DisplayName("같은 피드를 두 번 겹쳐 지우면 한쪽은 200, 다른 쪽은 이미 지워진 행을 지우다 500 C402이고, 이미지 정리는 이긴 쪽 한 번이다")
    fun `같은 피드 삭제 겹침`() {
        val tree = rows.tree(boardId, members, contests, "twice")
        val before = TableSnapshot.take(jdbcTemplate)

        val responses = deleteTwice(tree)

        assertThat(responses.map { it.statusCode }).containsExactlyInAnyOrder(200, 500)
        ErrorResponseBytes.assertExact(responses.single { it.statusCode == 500 }, CommonErrorCode.INTERNAL_SERVER_ERROR)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(tree.rowIds()))
        assertThat(cleanupCalls()).containsExactly(tree.imageUrls)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(DeletePath::class)
    @DisplayName(
        "삭제가 딸린 행을 모두 지우고 고정 해제에서 기다리는 동안 먼저 만든 다른 피드에 댓글·댓글 좋아요·좋아요·태그·이미지·" +
            "콘테스트 기록과 다른 게시판 새 글을 넣으면 지금처럼 외래 키 검사 잠금에 걸리는 테이블만 기다리고, " +
            "그 피드·게시판의 기존 행을 고치거나 지우는 쿼리는 기다리지 않는다(지운 행에만 레코드 잠금)"
    )
    fun `삭제 중 다른 피드 행 쓰기가 기다리는 테이블`(path: DeletePath) {
        val newcomer = createAndSaveMember(memberId = "racenew", email = "new@example.com", socialId = "new")
        val neighbor = rows.tree(boardId, members, contests, "neighbor")
        val tree = rows.tree(boardId, members, contests, "race")
        rows.extraChildren(tree, extraMembers())
        rows.pin(boardId, tree.feedId)
        val writes = listOf(
            ConcurrentWriteProbe.neighborInserts(otherBoardId, neighbor, newcomer.id, contests),
            ConcurrentWriteProbe.neighborChanges(otherBoardId, neighbor)
        )

        val (response, waiting) = deleteWhileWriting(path, tree, writes)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(waiting).containsExactly(EXPECTED_WAITING.getValue(path), emptyList())
    }

    private fun deleteWhileWriting(
        path: DeletePath,
        tree: FeedTree,
        writes: List<Map<String, (FeedFixtureRows) -> Any>>
    ): Pair<Response, List<List<String>>> =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("board", boardId)
            val deletion = CompletableFuture.supplyAsync { delete(path, tree.feedId) }
            blocker.awaitWaiting("board")
            val waiting = writes.map { ConcurrentWriteProbe(dataSource).waitingTables(it) }
            blocker.commit()
            deletion.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to waiting
        }

    private fun extraMembers(): List<Long> = (1..EXTRA_MEMBERS).map {
        createAndSaveMember(memberId = "extra$it", email = "extra$it@example.com", socialId = "extra$it").id
    }

    private fun deleteWhileLiked(path: DeletePath, tree: FeedTree, newcomerId: Long): Response =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("feed_tag", tree.tagIds.last())
            val deletion = CompletableFuture.supplyAsync { delete(path, tree.feedId) }
            blocker.awaitWaiting("feed_tag")
            blocker.insert(NEW_FEED_LIKE, newcomerId, tree.feedId)
            blocker.commit()
            deletion.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

    private fun deleteTwice(tree: FeedTree): List<Response> =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("like_feed_comment", tree.commentLikeIds.first())
            val first = CompletableFuture.supplyAsync { delete(DeletePath.USER, tree.feedId) }
            blocker.awaitWaiting("like_feed_comment", 1)
            val second = CompletableFuture.supplyAsync { delete(DeletePath.USER, tree.feedId) }
            blocker.awaitWaiting("like_feed_comment", 2)
            blocker.commit()
            listOf(first, second).map { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
        }

    private fun rowToRace(tree: FeedTree, table: String): Long = when (table) {
        "like_feed_comment" -> tree.commentLikeIds.last()
        "feed_comment" -> tree.comments.sibling
        "like_feed" -> tree.feedLikeIds.last()
        "contest_winner" -> tree.winnerIds.single()
        "contest_participation" -> tree.participationIds.last()
        "feed_tag" -> tree.tagIds.last()
        "feed_image" -> tree.images.last().id
        else -> error("경합 대상이 아닌 테이블입니다: $table")
    }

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
        private const val EXTRA_MEMBERS = 10
        private const val TIMEOUT_SECONDS = 30L
        private const val NEW_FEED_LIKE = "INSERT INTO like_feed (member_id, feed_id, created_at, updated_at) " +
            "VALUES (?, ?, NOW(6), NOW(6))"
        private val EXPECTED_WAITING = mapOf(
            DeletePath.USER to listOf("like_feed_comment", "contest_winner"),
            DeletePath.ADMIN to listOf("like_feed_comment", "contest_winner"),
            DeletePath.BULK to emptyList()
        )
        private val RACED_TABLES = listOf(
            "like_feed_comment", "feed_comment", "like_feed", "contest_winner", "contest_participation",
            "feed_tag", "feed_image"
        )

        @JvmStatic
        fun pathsAndTables(): List<Arguments> =
            DeletePath.entries.flatMap { path -> RACED_TABLES.map { Arguments.of(path, it) } }
    }
}
