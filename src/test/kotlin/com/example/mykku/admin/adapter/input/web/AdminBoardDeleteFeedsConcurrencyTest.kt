package com.example.mykku.admin.adapter.input.web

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
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName(
    "게시판 삭제(feedAction=DELETE) 경합 기준 - 읽은 행이 사라지면 500 C402·전체 롤백·이미지 정리 없음(취소된 좋아요는 " +
        "200, BUG-25), 읽은 뒤 새 좋아요는 200, 읽은 뒤 지울 댓글에 달린 새 답글은 409 C302 (P39-② BUG-49)"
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
    @ValueSource(
        strings = ["feed_comment", "contest_winner", "contest_participation", "feed_tag", "feed_image", "feed"]
    )
    @DisplayName(
        "삭제가 읽은 행(좋아요·댓글 좋아요 밖)을 다른 트랜잭션이 지우고 커밋하면 500 C402 바이트이고, 그 행 말고는 게시판까지 " +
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
    @DisplayName("삭제가 좋아요를 읽고 지운 뒤 다른 회원의 새 좋아요가 커밋되면 200이고, 그 좋아요도 피드 삭제의 DB CASCADE로 함께 지워진다")
    fun `읽은 뒤 새 좋아요는 200`() {
        val newcomer = createAndSaveMember(memberId = "racenew", email = "new@example.com", socialId = "new")
        val fixture = saveFixture()
        val before = TableSnapshot.take(jdbcTemplate)

        val last = fixture.last

        val (response, _) = raceWithInsert("feed_tag", last.tagIds.last(), NEW_FEED_LIKE, newcomer.id, last.feedId)

        assertThat(response.statusCode).isEqualTo(200)
        TableSnapshot.take(jdbcTemplate).assertSameAs(fixture.expectedAfter(before))
        assertThat(cleanupCalls()).containsExactly(fixture.trees.flatMap { it.imageUrls } + LOGO)
    }

    @Test
    @DisplayName("삭제가 댓글을 읽은 뒤 아직 지우지 않은 댓글에 새 답글이 커밋되면 409 C302 바이트이고, 새 답글 말고는 모두 남으며 이미지 정리를 하지 않는다")
    fun `읽은 뒤 새 답글은 409`() {
        val fixture = saveFixture()
        val before = TableSnapshot.take(jdbcTemplate)
        val last = fixture.last

        val (response, replyId) =
            raceWithInsert("feed_comment", last.comments.reply, NEW_REPLY, last.feedId, last.comments.root)

        ErrorResponseBytes.assertExact(response, CommonErrorCode.DATA_INTEGRITY_VIOLATION)
        assertThat(rows.commentLink(replyId)).isEqualTo(FeedFixtureRows.CommentLink(last.feedId, last.comments.root))
        TableSnapshot.take(jdbcTemplate).withoutRows("feed_comment", listOf(replyId)).assertSameAs(before)
        assertThat(cleanupCalls()).isEmpty()
    }

    @Test
    @DisplayName(
        "삭제가 댓글을 읽은 뒤 이 게시판의 작은 id 글에 큰 id 글 댓글을 부모로 둔 새 답글이 커밋되면, " +
            "작은 id 글을 지울 때 그 답글도 함께 지워져(DB CASCADE) 200이고 이미지 정리도 지금과 같다"
    )
    fun `읽은 뒤 작은 id 글에 단 교차 답글은 200`() {
        val fixture = saveFixture()
        val (first, second) = fixture.trees
        val before = TableSnapshot.take(jdbcTemplate)

        val (response, _) =
            raceWithInsert("feed_comment", first.comments.sibling, NEW_REPLY, first.feedId, second.comments.root)

        assertThat(response.statusCode).isEqualTo(200)
        TableSnapshot.take(jdbcTemplate).assertSameAs(fixture.expectedAfter(before))
        assertThat(cleanupCalls()).containsExactly(fixture.trees.flatMap { it.imageUrls } + LOGO)
    }

    @Test
    @DisplayName(
        "게시판 삭제가 앞 글을 지우며 기다리는 동안 작성자가 그 게시판의 뒤 글을 지우면 작성자 삭제는 200이고, " +
            "게시판 삭제는 그 글 행이 이미 지워져 500 C402로 전부 롤백되며 이미지 정리는 작성자 삭제 한 번이다"
    )
    fun `게시판 삭제 중 그 게시판 뒤 글을 작성자가 지우면`() {
        val fixture = saveFixture()
        val (first, second) = fixture.trees
        val before = TableSnapshot.take(jdbcTemplate)

        val (boardResponse, feedResponse) = deleteFeedWhileBoardWaits(first.tagIds.last(), second.feedId)

        assertThat(feedResponse.statusCode).isEqualTo(200)
        ErrorResponseBytes.assertExact(boardResponse, CommonErrorCode.INTERNAL_SERVER_ERROR)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(second.rowIds()))
        assertThat(cleanupCalls()).containsExactly(second.imageUrls)
    }

    private fun deleteFeedWhileBoardWaits(lockedTagId: Long, feedId: Long): Pair<Response, Response> =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("feed_tag", lockedTagId)
            val deletion = CompletableFuture.supplyAsync { deleteBoard() }
            blocker.awaitWaiting("feed_tag")
            val feedResponse = deleteFeedAsAuthor(feedId)
            blocker.commit()
            deletion.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to feedResponse
        }

    private fun deleteFeedAsAuthor(feedId: Long): Response =
        RestAssured.given().headers(createAuthHeaders(members.author)).delete("/api/v1/feeds/{feedId}", feedId)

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

    private fun raceWithInsert(table: String, lockedId: Long, insert: String, vararg args: Any?): Pair<Response, Long> =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock(table, lockedId)
            val deletion = CompletableFuture.supplyAsync { deleteBoard() }
            blocker.awaitWaiting(table)
            val insertedId = blocker.insert(insert, *args)
            blocker.commit()
            deletion.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to insertedId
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
        const val NEW_FEED_LIKE = "INSERT INTO like_feed (member_id, feed_id, created_at, updated_at) " +
            "VALUES (?, ?, NOW(6), NOW(6))"
        const val NEW_REPLY = "INSERT INTO feed_comment (content, like_count, feed_id, parent_comment_id, member_id, " +
            "created_at, updated_at) VALUES ('새 답글', 0, ?, ?, NULL, NOW(6), NOW(6))"
    }
}
