package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.FeedTree
import com.example.mykku.util.LockWaits
import com.example.mykku.util.RowLockBlocker
import com.example.mykku.util.TableSnapshot
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName(
    "어드민 피드 삭제(단건·일괄)도 딸린 행을 지우기 전에 피드 행을 잠그고 일괄은 id 오름차순으로 잠가, 앱 삭제·다른 일괄 " +
        "삭제와 겹쳐도 교착 없이 차례로 처리된다 (BUG-20 교차 리뷰)"
)
class AdminFeedDeleteLockOrderTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private val rows: FeedFixtureRows by lazy { FeedFixtureRows(jdbcTemplate) }
    private val lockWaits: LockWaits by lazy { LockWaits(jdbcTemplate) }
    private lateinit var members: FeedFixtureRows.Members
    private lateinit var contests: FeedFixtureRows.Contests
    private var boardId = 0L
    private lateinit var adminSession: String

    @BeforeEach
    fun setUp() {
        lockWaits.requirePerformanceSchema()
        fillConnectionPool(POOL_CONNECTIONS)
        adminSession = getAdminSessionId()
        val author = createAndSaveMember(memberId = "orderauthor", email = "author@example.com", socialId = "author")
        val liker = createAndSaveMember(memberId = "orderliker", email = "liker@example.com", socialId = "liker")
        members = FeedFixtureRows.Members(author.id, liker.id)
        boardId = requirePersistedId(createAndSaveBoard(title = "잠금 순서 게시판").id, "BoardJpaEntity")
        contests = rows.contests()
    }

    @Test
    fun `어드민 단건 삭제가 딸린 행을 지우는 동안 작성자가 같은 글을 지우면 피드 행을 기다렸다가 404 FD001이다`() {
        val tree = rows.tree(boardId, members, contests, "single")
        val before = TableSnapshot.take(jdbcTemplate)

        val race = raceBehindImage(tree, { adminDelete(tree.feedId) }, { authorDelete(tree.feedId) })

        assertThat(race.lateDoneBeforeRelease).isFalse()
        assertThat(race.early.statusCode).isEqualTo(OK)
        ErrorResponseBytes.assertExact(race.late, FeedErrorCode.FEED_NOT_FOUND)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(tree.rowIds()))
        assertThat(cleanupCalls()).containsExactly(tree.imageUrls)
    }

    @Test
    fun `일괄 삭제가 뒤 글의 딸린 행을 지우는 동안 작성자가 그 글을 지우면 피드 행을 기다렸다가 404 FD001이다`() {
        val first = rows.tree(boardId, members, contests, "first")
        val second = rows.tree(boardId, members, contests, "second")
        val before = TableSnapshot.take(jdbcTemplate)

        val race = raceBehindImage(second, { bulkDelete(first.feedId, second.feedId) }, { authorDelete(second.feedId) })

        assertThat(race.lateDoneBeforeRelease).isFalse()
        assertThat(race.early.statusCode).isEqualTo(OK)
        ErrorResponseBytes.assertExact(race.late, FeedErrorCode.FEED_NOT_FOUND)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(first.rowIds()).withoutRows(second.rowIds()))
        assertThat(cleanupCalls()).containsExactly(first.imageUrls + second.imageUrls)
    }

    @Test
    fun `조건 일괄 삭제가 뒤 글의 딸린 행을 지우는 동안 작성자가 그 글을 지우면 피드 행을 기다렸다가 404 FD001이다`() {
        val first = rows.tree(boardId, members, contests, "filterfirst")
        val second = rows.tree(boardId, members, contests, "filtersecond")
        val before = TableSnapshot.take(jdbcTemplate)

        val race = raceBehindImage(second, { filterDelete(FIXTURE_TITLE) }, { authorDelete(second.feedId) })

        assertThat(race.lateDoneBeforeRelease).isFalse()
        assertThat(race.early.statusCode).isEqualTo(OK)
        ErrorResponseBytes.assertExact(race.late, FeedErrorCode.FEED_NOT_FOUND)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(first.rowIds()).withoutRows(second.rowIds()))
        assertThat(cleanupCalls()).containsExactly(first.imageUrls + second.imageUrls)
    }

    @Test
    fun `같은 두 글을 반대 순서로 보낸 일괄 삭제 두 건은 id 오름차순으로 잠가 하나는 200, 다른 하나는 차례로 보낸 두 번째처럼 400이다`() {
        val first = rows.tree(boardId, members, contests, "ascfirst")
        val second = rows.tree(boardId, members, contests, "ascsecond")

        val responses = bulkDeletesBehindFeedLock(first.feedId, second.feedId)

        assertThat(responses.map { it.statusCode }).containsExactlyInAnyOrder(OK, BAD_REQUEST)
        val rejected = responses.single { it.statusCode == BAD_REQUEST }.jsonPath()
        assertThat(rejected.getList<Long>("invalidFeedIds", Long::class.java))
            .containsExactlyInAnyOrder(first.feedId, second.feedId)
    }

    private fun bulkDeletesBehindFeedLock(firstId: Long, secondId: Long): List<Response> =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("feed", firstId)
            val ascending = CompletableFuture.supplyAsync { bulkDelete(firstId, secondId) }
            blocker.awaitWaiting("feed")
            val descending = CompletableFuture.supplyAsync { bulkDelete(secondId, firstId) }
            lockWaits.awaitRowLockWaitsOrDone(BOTH_WAITING, descending)
            blocker.commit()
            listOf(ascending, descending).map { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
        }

    private fun <A, B> raceBehindImage(tree: FeedTree, first: () -> A, second: () -> B): Race<A, B> =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("feed_image", tree.images.last().id)
            val early = CompletableFuture.supplyAsync(first)
            blocker.awaitWaiting("feed_image")
            val late = CompletableFuture.supplyAsync(second)
            lockWaits.awaitRowLockWaitsOrDone(BOTH_WAITING, late)
            val lateDone = late.isDone
            blocker.commit()
            Race(early.get(TIMEOUT_SECONDS, TimeUnit.SECONDS), late.get(TIMEOUT_SECONDS, TimeUnit.SECONDS), lateDone)
        }

    private fun adminDelete(feedId: Long): Response =
        RestAssured.given().sessionId(adminSession).delete("/admin/api/v1/feeds/{feedId}", feedId)

    private fun bulkDelete(vararg feedIds: Long): Response =
        RestAssured.given().sessionId(adminSession).contentType(ContentType.JSON)
            .body(mapOf("feedIds" to feedIds.toList()))
            .post("/admin/api/v1/boards/{boardId}/feeds/bulk-delete", boardId)

    private fun filterDelete(keyword: String): Response =
        RestAssured.given().sessionId(adminSession).contentType(ContentType.JSON)
            .body(mapOf("keyword" to keyword))
            .post("/admin/api/v1/boards/{boardId}/feeds/bulk-delete", boardId)

    private fun authorDelete(feedId: Long): Response =
        RestAssured.given().headers(createAuthHeaders(members.author)).delete("/api/v1/feeds/{feedId}", feedId)

    private fun cleanupCalls(): List<List<String>> {
        awaitImageCleanup()
        return testImageUploadService.deleteAllCalls.map { it.urls }
    }

    private data class Race<A, B>(val early: A, val late: B, val lateDoneBeforeRelease: Boolean)

    private companion object {
        const val OK = 200
        const val BAD_REQUEST = 400
        const val POOL_CONNECTIONS = 5
        const val BOTH_WAITING = 2
        const val TIMEOUT_SECONDS = 30L
        const val FIXTURE_TITLE = "글"
    }
}
