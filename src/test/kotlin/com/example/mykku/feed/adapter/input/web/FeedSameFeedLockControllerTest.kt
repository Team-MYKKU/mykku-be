package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.FeedTree
import com.example.mykku.util.LockWaits
import com.example.mykku.util.MultipartParts
import com.example.mykku.util.PooledLockWaitTimeout
import com.example.mykku.util.RowLockBlocker
import com.example.mykku.util.SqlShapes
import com.example.mykku.util.TableSnapshot
import com.zaxxer.hikari.HikariDataSource
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName(
    "같은 피드의 앱 수정(PATCH)·삭제(DELETE)는 피드 행 잠금을 첫 쿼리로 잡아 차례로 보낸 것과 같은 결과다 " +
        "(BUG-20, 삭제가 잡은 동안의 다른 회원 좋아요·댓글 등록은 409 C302)"
)
class FeedSameFeedLockControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private val rows: FeedFixtureRows by lazy { FeedFixtureRows(jdbcTemplate) }
    private val lockWaits: LockWaits by lazy { LockWaits(jdbcTemplate) }
    private lateinit var members: FeedFixtureRows.Members
    private lateinit var contests: FeedFixtureRows.Contests
    private var boardId = 0L
    private var newcomerPk = 0L

    @BeforeEach
    fun setUp() {
        lockWaits.requirePerformanceSchema()
        fillConnectionPool(POOL_CONNECTIONS)
        val author = createAndSaveMember(memberId = "lockauthor", email = "author@example.com", socialId = "author")
        val liker = createAndSaveMember(memberId = "lockliker", email = "liker@example.com", socialId = "liker")
        newcomerPk = createAndSaveMember(memberId = "locknew", email = "new@example.com", socialId = "new").id
        members = FeedFixtureRows.Members(author.id, liker.id)
        boardId = requirePersistedId(createAndSaveBoard(title = "잠금 게시판").id, "BoardJpaEntity")
        contests = rows.contests()
    }

    @Test
    fun `같은 피드 삭제 두 번 - 먼저 잠근 삭제가 200이고 뒤 삭제는 404 FD001이며 이미지 정리는 한 번이다`() {
        val tree = rows.tree(boardId, members, contests, "twice")
        val before = TableSnapshot.take(jdbcTemplate)

        val race = raceBehind(commentLikeLock(tree), { delete(tree.feedId) }, { delete(tree.feedId) })

        assertThat(race.early.statusCode).isEqualTo(OK)
        ErrorResponseBytes.assertExact(race.late, FeedErrorCode.FEED_NOT_FOUND)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(tree.rowIds()))
        assertThat(cleanupCalls()).containsExactly(tree.imageUrls)
    }

    @Test
    fun `태그 없는 피드의 태그 수정 두 번 - 둘 다 200이고 늦게 잠근 요청의 태그만 남는다`() {
        val feedId = rows.feed(boardId, members.author)

        val race = raceBehind(rangeLock("feed_tag", feedId), { patch(feedId, TAGS_A) }, { patch(feedId, TAGS_B) })

        assertThat(listOf(race.early.statusCode, race.late.statusCode)).containsExactly(OK, OK)
        assertThat(tagsOf(feedId)).containsExactly("b")
    }

    @Test
    fun `이미지 5장 피드에 5장씩 더하는 수정 두 번 - 늦은 요청은 400 FD102이고 그 요청이 올린 이미지는 지운다`() {
        val feedId = rows.feed(boardId, members.author)
        repeat(EXISTING_IMAGES) { rows.image(feedId, "existing$it.jpg") }

        val race = raceBehind(rangeLock("feed_image", feedId),
            { patch(feedId, NO_CHANGE, images = 5) }, { patch(feedId, NO_CHANGE, images = 5) })

        assertThat(race.early.statusCode).isEqualTo(OK)
        ErrorResponseBytes.assertExact(race.late, FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED)
        assertThat(imageCountOf(feedId)).isEqualTo(MAX_IMAGES)
        val lateUploads = testImageUploadService.uploadedUrls.drop(5)
        assertThat(awaitDeletedImageUrls()).containsExactlyInAnyOrderElementsOf(lateUploads)
    }

    @Test
    fun `이미지 10장 피드의 한 장을 지우는 수정이 잠근 동안 한 장을 더하는 수정은 잠근 뒤 다시 세어 200이다`() {
        val feedId = rows.feed(boardId, members.author)
        val removed = (1..MAX_IMAGES).map { rows.image(feedId, "full$it.jpg").id }.first()
        var boundDuringUpload: List<String>? = null
        testImageUploadService.beforeNextUpload { boundDuringUpload = boundTransactionResources() }

        val race = raceBehind(rangeLock("feed_tag", feedId),
            { patch(feedId, """{"tags":["a"],"deleteImageIds":[$removed]}""") }, { patch(feedId, NO_CHANGE, 1) })

        assertThat(race.lateDoneBeforeRelease).isFalse()
        assertThat(listOf(race.early.statusCode, race.late.statusCode)).containsExactly(OK, OK)
        assertThat(imageCountOf(feedId)).isEqualTo(MAX_IMAGES)
        assertThat(boundDuringUpload).isEmpty()
    }

    @Test
    fun `삭제가 잠근 뒤 들어온 수정은 404 FD001이고 수정이 올린 이미지는 지운다`() {
        val tree = rows.tree(boardId, members, contests, "deletefirst")
        val before = TableSnapshot.take(jdbcTemplate)

        val race = raceBehind(commentLikeLock(tree), { delete(tree.feedId) }, { patch(tree.feedId, TAGS_A, 1) })

        assertThat(race.early.statusCode).isEqualTo(OK)
        ErrorResponseBytes.assertExact(race.late, FeedErrorCode.FEED_NOT_FOUND)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(tree.rowIds()))
        assertThat(awaitDeletedImageUrls()).containsAll(testImageUploadService.uploadedUrls)
    }

    @Test
    fun `수정이 잠근 뒤 들어온 삭제는 수정 결과까지 지우고 둘 다 200이다`() {
        val tree = rows.tree(boardId, members, contests, "patchfirst")
        val before = TableSnapshot.take(jdbcTemplate)

        val race = raceBehind(rangeLock("feed_tag", tree.feedId),
            { patch(tree.feedId, TITLE_AND_TAGS, images = 1) }, { delete(tree.feedId) })

        assertThat(listOf(race.early.statusCode, race.late.statusCode)).containsExactly(OK, OK)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(tree.rowIds()))
        assertThat(cleanupCalls().single()).containsExactlyInAnyOrderElementsOf(
            tree.imageUrls + testImageUploadService.uploadedUrls
        )
    }

    @Test
    fun `삭제가 잠근 동안 다른 회원이 좋아요를 누르면 409 C302이고 좋아요 행이 남지 않는다`() {
        val tree = rows.tree(boardId, members, contests, "likerace")

        val race = raceBehind(commentLikeLock(tree), { delete(tree.feedId) }, { like(tree.feedId) })

        assertThat(race.early.statusCode).isEqualTo(OK)
        ErrorResponseBytes.assertExact(race.late, CommonErrorCode.DATA_INTEGRITY_VIOLATION)
        assertThat(count("SELECT COUNT(*) FROM like_feed WHERE member_id = ?", newcomerPk)).isZero()
    }

    @Test
    fun `삭제가 잠근 동안 다른 회원이 댓글을 쓰면 409 C302이고 댓글 행이 남지 않는다`() {
        val tree = rows.tree(boardId, members, contests, "commentrace")

        val race = raceBehind(commentLikeLock(tree), { delete(tree.feedId) }, { comment(tree.feedId) })

        assertThat(race.early.statusCode).isEqualTo(OK)
        ErrorResponseBytes.assertExact(race.late, CommonErrorCode.DATA_INTEGRITY_VIOLATION)
        assertThat(count("SELECT COUNT(*) FROM feed_comment WHERE member_id = ?", newcomerPk)).isZero()
    }

    @Test
    fun `삭제가 잠근 동안 그 피드 댓글에 단 답글은 부모 댓글 잠금과 교착해 409 C301이고 삭제는 200으로 모든 행을 지운다`() {
        val tree = rows.tree(boardId, members, contests, "replyrace")
        val before = TableSnapshot.take(jdbcTemplate)
        val reply = { comment(tree.feedId, parentId = tree.comments.sibling) }

        val race = raceBehind(commentLikeLock(tree), { delete(tree.feedId) }, reply)

        assertThat(race.early.statusCode).isEqualTo(OK)
        ErrorResponseBytes.assertExact(race.late, CommonErrorCode.RESOURCE_LOCK_CONFLICT)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(tree.rowIds()))
    }

    @Test
    fun `수정이 잠근 동안 다른 회원의 좋아요는 수정이 끝날 때까지 기다렸다가 200이다`() {
        val feedId = rows.feed(boardId, members.author)

        val race = raceBehind(rangeLock("feed_tag", feedId), { patch(feedId, TAGS_A) }, { like(feedId) })

        assertThat(race.lateDoneBeforeRelease).isFalse()
        assertThat(listOf(race.early.statusCode, race.late.statusCode)).containsExactly(OK, OK)
        assertThat(count("SELECT COUNT(*) FROM like_feed WHERE member_id = ?", newcomerPk)).isOne()
    }

    @Test
    fun `수정은 사전 검사 연결을 돌려준 뒤 업로드하므로 S3 업로드 동안 DB 연결을 쥐지 않는다`() {
        val feedId = rows.feed(boardId, members.author)
        val pool = dataSource.unwrap(HikariDataSource::class.java)
        var activeDuringUpload = -1
        testImageUploadService.beforeNextUpload { activeDuringUpload = pool.hikariPoolMXBean.activeConnections }

        assertThat(patch(feedId, TAGS_A, images = 1).statusCode).isEqualTo(OK)

        assertThat(activeDuringUpload).isZero()
    }

    @Test
    fun `피드 행 잠금 대기가 innodb_lock_wait_timeout을 넘으면 수정·삭제 모두 409 C301이고 아무것도 바꾸지 않는다`() {
        val tree = rows.tree(boardId, members, contests, "timeout")
        val before = TableSnapshot.take(jdbcTemplate)

        val (patched, deleted) = PooledLockWaitTimeout(dataSource, LOCK_WAIT_SECONDS).use {
            RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
                blocker.lock("feed", tree.feedId)
                patch(tree.feedId, TITLE_AND_TAGS, images = 1) to delete(tree.feedId)
            }
        }

        ErrorResponseBytes.assertExact(patched, CommonErrorCode.RESOURCE_LOCK_CONFLICT)
        ErrorResponseBytes.assertExact(deleted, CommonErrorCode.RESOURCE_LOCK_CONFLICT)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before)
        assertThat(awaitDeletedImageUrls()).containsExactlyElementsOf(testImageUploadService.uploadedUrls)
    }

    @Test
    fun `삭제는 인증 다음 첫 쿼리로 피드 행을 잠근다`() {
        val tree = rows.tree(boardId, members, contests, "deletesql")

        val sql = SqlShapes.captureOnRequestThreads { assertThat(delete(tree.feedId).statusCode).isEqualTo(OK) }

        assertThat(sql[1]).startsWith("select").contains(" from feed ").contains(" for update")
        assertThat(sql.filter { it.contains(" for update") }).hasSize(1)
    }

    @Test
    fun `수정은 엔티티 없는 사전 검사 네 쿼리 뒤 쓰기 트랜잭션의 첫 쿼리로 피드 행을 잠근다`() {
        val feedId = rows.feed(boardId, members.author)
        val imageId = rows.image(feedId, "remove.jpg").id

        val patchSql = SqlShapes.captureOnRequestThreads {
            assertThat(patch(feedId, """{"tags":["a"],"deleteImageIds":[$imageId]}""", 1).statusCode).isEqualTo(OK)
        }

        assertThat(patchSql.subList(1, PATCH_LOCK_INDEX)).satisfiesExactly(
            { assertThat(it).isEqualTo("select id as id, member_id as memberid from feed where id = ?") },
            { assertThat(it).matches("select [a-z0-9_]+\\.visibility from feed [a-z0-9_]+ left join board .*") },
            { assertThat(it).startsWith("select count(").contains(" from feed_image ").doesNotContain(" in (") },
            { assertThat(it).startsWith("select count(").contains(" from feed_image ").contains(" in (?)") }
        )
        assertThat(patchSql[PATCH_LOCK_INDEX]).contains(" from feed ").contains(" for update")
        assertThat(patchSql.filter { it.contains(" for update") }).hasSize(1)
    }

    private fun <A, B> raceBehind(lock: (RowLockBlocker) -> String, first: () -> A, second: () -> B): Race<A, B> =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            val waitTable = lock(blocker)
            val early = CompletableFuture.supplyAsync(first)
            blocker.awaitWaiting(waitTable)
            val late = CompletableFuture.supplyAsync(second)
            lockWaits.awaitRowLockWaitsOrDone(BOTH_WAITING, late)
            val lateDone = late.isDone
            blocker.commit()
            Race(early.get(TIMEOUT_SECONDS, TimeUnit.SECONDS), late.get(TIMEOUT_SECONDS, TimeUnit.SECONDS), lateDone)
        }

    private fun commentLikeLock(tree: FeedTree): (RowLockBlocker) -> String = {
        it.lock("like_feed_comment", tree.commentLikeIds.first())
        "like_feed_comment"
    }

    private fun rangeLock(table: String, feedId: Long): (RowLockBlocker) -> String = {
        it.execute("SELECT id FROM `$table` WHERE feed_id = ? FOR UPDATE", feedId)
        table
    }

    private fun delete(feedId: Long): Response = asAuthor().delete(PATH, feedId)

    private fun patch(feedId: Long, json: String, images: Int = 0): Response {
        val spec = asAuthor().contentType(ContentType.MULTIPART).multiPart(jsonPart(json))
        repeat(images) { spec.multiPart(MultipartParts.image("images", "new$it.png")) }
        return spec.patch(PATH, feedId)
    }

    private fun like(feedId: Long): Response =
        RestAssured.given().headers(createAuthHeaders(newcomerPk)).post("/api/v1/likes/feeds/{feedId}", feedId)

    private fun comment(feedId: Long, parentId: Long? = null): Response =
        RestAssured.given().headers(createAuthHeaders(newcomerPk)).contentType(ContentType.JSON)
            .body("""{"content":"잠금 중 댓글","parentCommentId":$parentId}""").post("$PATH/comments", feedId)

    private fun asAuthor() = RestAssured.given().headers(createAuthHeaders(members.author))

    private fun jsonPart(json: String) = MultiPartSpecBuilder(json).controlName("request")
        .mimeType(MediaType.APPLICATION_JSON_VALUE).charset(Charsets.UTF_8).build()

    private fun tagsOf(feedId: Long): List<String> =
        jdbcTemplate.queryForList(TAG_TITLES, String::class.java, feedId).requireNoNulls()

    private fun boundTransactionResources(): List<String> =
        TransactionSynchronizationManager.getResourceMap().keys.map { it.toString() }

    private fun imageCountOf(feedId: Long): Int = count("SELECT COUNT(*) FROM feed_image WHERE feed_id = ?", feedId)

    private fun count(sql: String, id: Long): Int = jdbcTemplate.queryForObject(sql, Int::class.java, id) ?: 0

    private fun cleanupCalls(): List<List<String>> {
        awaitImageCleanup()
        return testImageUploadService.deleteAllCalls.map { it.urls }
    }

    private data class Race<A, B>(val early: A, val late: B, val lateDoneBeforeRelease: Boolean)

    private companion object {
        const val PATH = "/api/v1/feeds/{feedId}"
        const val OK = 200
        const val POOL_CONNECTIONS = 5
        const val BOTH_WAITING = 2
        const val TIMEOUT_SECONDS = 30L
        const val LOCK_WAIT_SECONDS = 1
        const val EXISTING_IMAGES = 5
        const val MAX_IMAGES = 10
        const val PATCH_LOCK_INDEX = 5
        const val NO_CHANGE = "{}"
        const val TAG_TITLES = "SELECT title FROM feed_tag WHERE feed_id = ? ORDER BY id"
        const val TAGS_A = """{"tags":["a"]}"""
        const val TAGS_B = """{"tags":["b"]}"""
        const val TITLE_AND_TAGS = """{"title":"잠금 제목","tags":["잠금태그"]}"""
    }
}
