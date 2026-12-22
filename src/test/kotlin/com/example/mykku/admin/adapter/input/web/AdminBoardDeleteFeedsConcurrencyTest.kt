package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.FeedTree
import com.example.mykku.util.LockWaits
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
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataAccessException
import org.springframework.jdbc.core.JdbcTemplate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName(
    "게시판 삭제(feedAction=DELETE) 경합 기준 - 읽은 행이 사라지면 500 C402·전체 롤백·이미지 정리 없음(취소된 좋아요는 " +
        "200, BUG-25) (P39-② BUG-49). 글 행을 id 오름차순으로 먼저 잠가, 그동안의 작성자 삭제는 기다린 뒤 404 FD001, " +
        "좋아요는 409 C302, 답글은 교착 409 C301이다 (BUG-20 교차 리뷰)"
)
class AdminBoardDeleteFeedsConcurrencyTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private val rows: FeedFixtureRows by lazy { FeedFixtureRows(jdbcTemplate) }
    private lateinit var members: FeedFixtureRows.Members
    private lateinit var contests: FeedFixtureRows.Contests
    private var neighborBoardId = 0L
    private var boardId = 0L
    private lateinit var adminSession: String

    @BeforeEach
    fun setUp() {
        fillConnectionPool(POOL_CONNECTIONS)
        adminSession = getAdminSessionId()
        val author = createAndSaveMember(memberId = "raceauthor", email = "author@example.com", socialId = "author")
        val liker = createAndSaveMember(memberId = "raceliker", email = "liker@example.com", socialId = "liker")
        members = FeedFixtureRows.Members(author.id, liker.id)
        neighborBoardId = requirePersistedId(createAndSaveBoard(title = "먼저 만든 게시판").id, "BoardJpaEntity")
        boardId = requirePersistedId(createAndSaveBoard(title = "경합 게시판").id, "BoardJpaEntity")
        contests = rows.contests()
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["feed_comment", "contest_winner", "contest_participation", "feed_tag", "feed_image"])
    @DisplayName(
        "삭제가 읽은 행(글 행·좋아요·댓글 좋아요 밖)을 다른 트랜잭션이 지우고 커밋하면 500 C402 바이트이고, 그 행 말고는 게시판까지 " +
            "모두 남으며 이미지 정리를 하지 않는다"
    )
    fun `읽은 행이 사라지면 C402`(table: String) {
        val fixture = saveFixture()
        val lockedId = rowToRace(fixture, table)
        val before = TableSnapshot.take(jdbcTemplate)

        val response = RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock(table, lockedId)
            val deletion = CompletableFuture.supplyAsync { deleteBoard() }
            blocker.awaitWaiting(table)
            blocker.deleteAndCommit(table, lockedId)
            deletion.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INTERNAL_SERVER_ERROR)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(table, listOf(lockedId)))
        assertThat(cleanupCalls()).isEmpty()
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["like_feed_comment", "like_feed"])
    @DisplayName("삭제가 읽은 좋아요·댓글 좋아요를 다른 요청이 먼저 취소(행 삭제 커밋)하면 그 행 없이 지워 200이다 (BUG-25)")
    fun `읽은 좋아요가 취소되면 200`(table: String) {
        val fixture = saveFixture()
        val lockedId = rowToRace(fixture, table)
        val before = TableSnapshot.take(jdbcTemplate)

        val response = RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock(table, lockedId)
            val deletion = CompletableFuture.supplyAsync { deleteBoard() }
            blocker.awaitWaiting(table)
            blocker.deleteAndCommit(table, lockedId)
            deletion.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

        assertThat(response.statusCode).isEqualTo(200)
        TableSnapshot.take(jdbcTemplate).assertSameAs(fixture.expectedAfter(before))
        assertThat(cleanupCalls()).containsExactly(fixture.trees.flatMap { it.imageUrls } + LOGO)
    }

    @Test
    @DisplayName(
        "게시판 삭제가 잠그려던 글을 다른 트랜잭션이 먼저 지우고 커밋하면 그 글을 빼고 나머지 글과 게시판을 지워 200이다" +
            "(교차 리뷰: 글 행을 먼저 잠근다. 전에는 그 글 삭제가 0행이라 500 C402였다)"
    )
    fun `잠그려던 글이 먼저 지워지면 200`() {
        val fixture = saveFixture()
        val before = TableSnapshot.take(jdbcTemplate)

        val response = RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("feed", fixture.emptyFeed)
            val deletion = CompletableFuture.supplyAsync { deleteBoard() }
            blocker.awaitWaiting("feed")
            blocker.deleteAndCommit("feed", fixture.emptyFeed)
            deletion.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

        assertThat(response.statusCode).isEqualTo(200)
        TableSnapshot.take(jdbcTemplate).assertSameAs(fixture.expectedAfter(before))
        assertThat(cleanupCalls()).containsExactly(fixture.trees.flatMap { it.imageUrls } + LOGO)
    }

    @Test
    @DisplayName(
        "게시판 삭제가 글 행을 먼저 잠그고 좋아요를 지운 뒤 기다리는 동안 다른 회원이 좋아요를 누르면 삭제가 끝날 때까지 " +
            "기다렸다가 409 C302이고 게시판 삭제는 200이다(교차 리뷰. 전에는 좋아요 200 뒤 DB CASCADE로 지워졌다)"
    )
    fun `잠근 동안 새 좋아요는 409`() {
        val newcomer = createAndSaveMember(memberId = "racenew", email = "new@example.com", socialId = "new")
        val fixture = saveFixture()
        val before = TableSnapshot.take(jdbcTemplate)
        val last = fixture.last

        val (response, liked) = raceWithRequest("feed_tag", last.tagIds.last()) { like(newcomer.id, last.feedId) }

        assertThat(response.statusCode).isEqualTo(200)
        ErrorResponseBytes.assertExact(liked, CommonErrorCode.DATA_INTEGRITY_VIOLATION)
        TableSnapshot.take(jdbcTemplate).assertSameAs(fixture.expectedAfter(before))
        assertThat(cleanupCalls()).containsExactly(fixture.trees.flatMap { it.imageUrls } + LOGO)
    }

    @Test
    @DisplayName(
        "게시판 삭제가 글 행을 먼저 잠그고 댓글을 지우며 기다리는 동안 아직 지우지 않은 댓글에 단 답글은 부모 댓글 잠금과 " +
            "교착해 409 C301이고 게시판 삭제는 200이다(앱 삭제와 같다. 교차 리뷰 전에는 답글이 커밋되고 게시판 삭제가 409 C302였다)"
    )
    fun `잠근 동안 새 답글은 교착 409`() {
        val fixture = saveFixture()
        val before = TableSnapshot.take(jdbcTemplate)
        val last = fixture.last

        val (response, reply) =
            raceWithRequest("feed_comment", last.comments.reply) { reply(last.feedId, last.comments.root) }

        assertThat(response.statusCode).isEqualTo(200)
        ErrorResponseBytes.assertExact(reply, CommonErrorCode.RESOURCE_LOCK_CONFLICT)
        TableSnapshot.take(jdbcTemplate).assertSameAs(fixture.expectedAfter(before))
        assertThat(cleanupCalls()).containsExactly(fixture.trees.flatMap { it.imageUrls } + LOGO)
    }

    @Test
    @DisplayName(
        "게시판 삭제가 글 행을 먼저 잠근 동안 작은 id 글에 큰 id 글 댓글을 부모로 둔 답글 행을 넣으면 그 INSERT는 게시판 삭제를 " +
            "기다리다 실패하고 게시판 삭제는 200이다(교차 리뷰. 전에는 답글이 커밋되고 DB CASCADE로 함께 지워졌다)"
    )
    fun `잠근 동안 작은 id 글에 단 교차 답글은 들어가지 않는다`() {
        val fixture = saveFixture()
        val (first, second) = fixture.trees
        val before = TableSnapshot.take(jdbcTemplate)

        val (response, inserted) = raceWithRequest("feed_comment", first.comments.sibling) {
            runCatching { jdbcTemplate.update(NEW_REPLY, first.feedId, second.comments.root) }
        }

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(inserted.exceptionOrNull()).isInstanceOf(DataAccessException::class.java)
        TableSnapshot.take(jdbcTemplate).assertSameAs(fixture.expectedAfter(before))
        assertThat(cleanupCalls()).containsExactly(fixture.trees.flatMap { it.imageUrls } + LOGO)
    }

    @Test
    @DisplayName(
        "게시판 삭제가 앞 글을 지우며 기다리는 동안 작성자가 그 게시판의 뒤 글을 지우면 작성자 삭제는 게시판 삭제가 먼저 잠근 " +
            "글 행을 기다렸다가 404 FD001이고 게시판 삭제는 200이다(교차 리뷰: 교착 없이 차례로. 전에는 작성자 삭제 200·" +
            "게시판 삭제 500 C402였다)"
    )
    fun `게시판 삭제 중 그 게시판 뒤 글을 작성자가 지우면`() {
        val fixture = saveFixture()
        val (first, second) = fixture.trees
        val before = TableSnapshot.take(jdbcTemplate)

        val (boardResponse, feedResponse) = raceWithRequest("feed_tag", first.tagIds.last()) {
            deleteFeedAsAuthor(second.feedId)
        }

        assertThat(boardResponse.statusCode).isEqualTo(200)
        ErrorResponseBytes.assertExact(feedResponse, FeedErrorCode.FEED_NOT_FOUND)
        TableSnapshot.take(jdbcTemplate).assertSameAs(fixture.expectedAfter(before))
        assertThat(cleanupCalls()).containsExactly(fixture.trees.flatMap { it.imageUrls } + LOGO)
    }

    private fun deleteFeedAsAuthor(feedId: Long): Response =
        RestAssured.given().headers(createAuthHeaders(members.author)).delete("/api/v1/feeds/{feedId}", feedId)

    private fun like(memberPk: Long, feedId: Long): Response =
        RestAssured.given().headers(createAuthHeaders(memberPk)).post("/api/v1/likes/feeds/{feedId}", feedId)

    private fun reply(feedId: Long, parentId: Long): Response =
        RestAssured.given().headers(createAuthHeaders(members.liker)).contentType(ContentType.JSON)
            .body("""{"content":"삭제 중 답글","parentCommentId":$parentId}""")
            .post("/api/v1/feeds/{feedId}/comments", feedId)

    @Test
    @DisplayName(
        "게시판 삭제가 글과 딸린 행을 모두 지우고 게시판 행 잠금을 기다리는 동안 먼저 만든 다른 게시판 글에 댓글·댓글 좋아요·" +
            "좋아요·태그·이미지·콘테스트 기록과 새 글을 넣을 때 기다리는 테이블이 지금과 같고, 그 게시판·글의 기존 행을 고치거나 " +
            "지우는 쿼리는 기다리지 않는다(지운 행에만 레코드 잠금)"
    )
    fun `삭제 중 다른 게시판 행 쓰기가 기다리는 테이블`() {
        val newcomer = createAndSaveMember(memberId = "racenew", email = "new@example.com", socialId = "new")
        val neighbor = rows.tree(neighborBoardId, members, contests, "neighbor")
        val extras = extraMembers()
        saveFixture().trees.forEach { rows.extraChildren(it, extras) }
        repeat(EXTRA_FEEDS) { rows.feed(boardId, members.author) }
        val writes = listOf(
            ConcurrentWriteProbe.neighborInserts(neighborBoardId, neighbor, newcomer.id, contests),
            ConcurrentWriteProbe.neighborChanges(neighborBoardId, neighbor)
        )

        val (response, waiting) = deleteWhileWriting(writes)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(waiting).containsExactly(EXPECTED_WAITING, emptyList())
    }

    private fun deleteWhileWriting(
        writes: List<Map<String, (FeedFixtureRows) -> Any>>
    ): Pair<Response, List<List<String>>> =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("board", boardId)
            val deletion = CompletableFuture.supplyAsync { deleteBoard() }
            blocker.awaitWaiting("board")
            val waiting = writes.map { ConcurrentWriteProbe(dataSource).waitingTables(it) }
            blocker.commit()
            deletion.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to waiting
        }

    private fun extraMembers(): List<Long> = (1..EXTRA_MEMBERS).map {
        createAndSaveMember(memberId = "extra$it", email = "extra$it@example.com", socialId = "extra$it").id
    }

    private fun <T> raceWithRequest(table: String, lockedId: Long, request: () -> T): Pair<Response, T> =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock(table, lockedId)
            val deletion = CompletableFuture.supplyAsync { deleteBoard() }
            blocker.awaitWaiting(table)
            val requested = CompletableFuture.supplyAsync(request)
            LockWaits(jdbcTemplate).awaitRowLockWaitsOrDone(BOTH_WAITING, requested)
            assertThat(requested.isDone).isFalse()
            blocker.commit()
            deletion.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to requested.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

    private fun saveFixture(): Fixture {
        val empty = rows.feed(boardId, members.author)
        val first = rows.tree(boardId, members, contests, "first")
        val second = rows.tree(boardId, members, contests, "second")
        return Fixture(listOf(first, second), empty)
    }

    private fun rowToRace(fixture: Fixture, table: String): Long = when (table) {
        "like_feed_comment" -> fixture.last.commentLikeIds.last()
        "feed_comment" -> fixture.last.comments.sibling
        "like_feed" -> fixture.last.feedLikeIds.last()
        "contest_winner" -> fixture.last.winnerIds.single()
        "contest_participation" -> fixture.last.participationIds.last()
        "feed_tag" -> fixture.last.tagIds.last()
        "feed_image" -> fixture.last.images.last().id
        "feed" -> fixture.emptyFeed
        else -> error("경합 대상이 아닌 테이블입니다: $table")
    }

    private fun deleteBoard(): Response =
        RestAssured.given().sessionId(adminSession).urlEncodingEnabled(false)
            .delete("/admin/api/v1/boards/$boardId?feedAction=DELETE")

    private fun cleanupCalls(): List<List<String>> {
        awaitImageCleanup()
        return testImageUploadService.deleteAllCalls.map { it.urls }
    }

    private inner class Fixture(val trees: List<FeedTree>, val emptyFeed: Long) {
        val last: FeedTree get() = trees.last()

        fun expectedAfter(before: TableSnapshot): TableSnapshot =
            trees.fold(before) { snapshot, tree -> snapshot.withoutRows(tree.rowIds()) }
                .withoutRows("feed", listOf(emptyFeed))
                .withoutRows("board", listOf(boardId))
    }

    private companion object {
        val EXPECTED_WAITING = listOf(
            "feed_comment", "like_feed_comment", "like_feed", "feed_tag", "feed_image", "contest_participation",
            "contest_winner"
        )
        const val POOL_CONNECTIONS = 5
        const val EXTRA_MEMBERS = 10
        const val EXTRA_FEEDS = 20
        const val TIMEOUT_SECONDS = 30L
        const val LOGO = "test_logo.png"
        const val BOTH_WAITING = 2
        const val NEW_REPLY = "INSERT INTO feed_comment (content, like_count, feed_id, parent_comment_id, member_id, " +
            "created_at, updated_at) VALUES ('새 답글', 0, ?, ?, NULL, NOW(6), NOW(6))"
    }
}
