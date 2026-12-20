package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.FeedTree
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
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("피드 삭제 3경로(앱 삭제·어드민 단건·어드민 일괄)의 지우는 행·남는 행·응답 바이트·커밋 뒤 이미지 정리 기준 (P39-② MAINT-43)")
class FeedDeleteCascadeResultControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val rows: FeedFixtureRows by lazy { FeedFixtureRows(jdbcTemplate) }
    private lateinit var members: FeedFixtureRows.Members
    private lateinit var contests: FeedFixtureRows.Contests
    private var boardId = 0L
    private var otherBoardId = 0L
    private lateinit var adminSession: String

    @BeforeEach
    fun setUp() {
        adminSession = getAdminSessionId()
        val author = createAndSaveMember(memberId = "delauthor", email = "author@example.com", socialId = "author")
        val liker = createAndSaveMember(memberId = "delliker", email = "liker@example.com", socialId = "liker")
        members = FeedFixtureRows.Members(author.id, liker.id)
        otherBoardId = requirePersistedId(createAndSaveBoard(title = "다른 게시판").id, "BoardJpaEntity")
        boardId = requirePersistedId(createAndSaveBoard(title = "지울 글 게시판").id, "BoardJpaEntity")
        contests = rows.contests()
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(DeletePath::class)
    @DisplayName(
        "피드와 댓글·답글·댓글 좋아요·좋아요·태그·이미지·콘테스트 참여·수상을 지우고 이 피드를 가리키는 고정을 모두 풀며, " +
            "다른 피드 행과 알림·신고·게시판 즐겨찾기는 남기고, 응답 바이트와 커밋 뒤 이미지 정리 대상이 지금과 같다"
    )
    fun `삭제 경로별 결과`(path: DeletePath) {
        val target = saveTargetWithNeighbors()
        val before = TableSnapshot.take(jdbcTemplate)

        val response = delete(path, target.tree.feedId)

        assertBody(response, SUCCESS_BODIES.getValue(path))
        TableSnapshot.take(jdbcTemplate).assertSameAs(expectedAfter(before, target))
        assertThat(cleanupCalls()).containsExactly(target.tree.imageUrls)
    }

    @Test
    @DisplayName("일괄 삭제로 두 피드를 지우면 두 피드의 딸린 행만 지우고, 커밋 뒤 두 피드의 이미지를 한 번에 정리한다")
    fun `일괄 삭제 두 피드`() {
        val first = rows.tree(boardId, members, contests, "first")
        rows.tree(boardId, members, contests, "kept")
        val second = rows.tree(boardId, members, contests, "second")
        val before = TableSnapshot.take(jdbcTemplate)

        val response = bulkDelete(listOf(second.feedId, first.feedId))

        assertBody(response, """{"message":"게시글을 삭제했습니다","data":{"deletedCount":2,"remainingCount":0}}""")
        TableSnapshot.take(jdbcTemplate).assertSameAs(before.withoutRows(first.rowIds()).withoutRows(second.rowIds()))
        assertThat(cleanupCalls().single()).containsExactlyInAnyOrderElementsOf(first.imageUrls + second.imageUrls)
    }

    @Test
    @DisplayName("다른 회원이 지우려 하면 403 FD201 바이트이고 어떤 행도 바뀌지 않으며 이미지 정리를 하지 않는다")
    fun `다른 회원의 삭제는 FD201`() {
        val target = saveTargetWithNeighbors()
        val before = TableSnapshot.take(jdbcTemplate)

        val response = RestAssured.given().headers(createAuthHeaders(members.liker))
            .delete(USER_PATH, target.tree.feedId)

        ErrorResponseBytes.assertExact(response, FeedErrorCode.FEED_FORBIDDEN_ACCESS)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before)
        assertThat(cleanupCalls()).isEmpty()
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = DeletePath::class, names = ["USER", "ADMIN"])
    @DisplayName("없는 피드는 404 FD001 바이트이고 어떤 행도 바뀌지 않으며 이미지 정리를 하지 않는다")
    fun `없는 피드는 FD001`(path: DeletePath) {
        val target = saveTargetWithNeighbors()
        val before = TableSnapshot.take(jdbcTemplate)

        val response = delete(path, target.tree.feedId + MISSING_ID_OFFSET)

        ErrorResponseBytes.assertExact(response, FeedErrorCode.FEED_NOT_FOUND)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before)
        assertThat(cleanupCalls()).isEmpty()
    }

    private fun saveTargetWithNeighbors(): Target {
        val kept = rows.tree(boardId, members, contests, "kept")
        val tree = rows.tree(boardId, members, contests, "target")
        val crossFeedReply = rows.comment(tree.feedId, kept.comments.root, members.liker)
        rows.pin(boardId, tree.feedId)
        rows.pin(otherBoardId, tree.feedId)
        rows.feedNotification(members.author, tree.feedId)
        rows.report(members.liker, "FEED", tree.feedId)
        rows.report(members.liker, "FEED_COMMENT", tree.comments.root)
        rows.boardLike(boardId, members.liker)
        return Target(tree, crossFeedReply)
    }

    private fun expectedAfter(before: TableSnapshot, target: Target): TableSnapshot =
        before.withoutRows(target.tree.rowIds())
            .withoutRows("feed_comment", listOf(target.crossFeedReply))
            .withValue("board", boardId, "pinned_feed_id", null)
            .withValue("board", otherBoardId, "pinned_feed_id", null)

    private fun delete(path: DeletePath, feedId: Long): Response = when (path) {
        DeletePath.USER -> RestAssured.given().headers(createAuthHeaders(members.author)).delete(USER_PATH, feedId)
        DeletePath.ADMIN -> RestAssured.given().sessionId(adminSession).delete(ADMIN_PATH, feedId)
        DeletePath.BULK -> bulkDelete(listOf(feedId))
    }

    private fun bulkDelete(feedIds: List<Long>): Response =
        RestAssured.given().sessionId(adminSession).contentType(ContentType.JSON)
            .body(mapOf("feedIds" to feedIds))
            .post(BULK_PATH, boardId)

    private fun assertBody(response: Response, body: String) {
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.contentType).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(body)
    }

    private fun cleanupCalls(): List<List<String>> {
        awaitImageCleanup()
        return testImageUploadService.deleteAllCalls.map { it.urls }
    }

    private data class Target(val tree: FeedTree, val crossFeedReply: Long)

    enum class DeletePath { USER, ADMIN, BULK }

    private companion object {
        const val USER_PATH = "/api/v1/feeds/{feedId}"
        const val ADMIN_PATH = "/admin/api/v1/feeds/{feedId}"
        const val BULK_PATH = "/admin/api/v1/boards/{boardId}/feeds/bulk-delete"
        const val MISSING_ID_OFFSET = 1_000L
        val SUCCESS_BODIES = mapOf(
            DeletePath.USER to """{"message":"피드가 성공적으로 삭제되었습니다.","data":{}}""",
            DeletePath.ADMIN to """{"message":"게시글이 삭제되었습니다","data":null}""",
            DeletePath.BULK to """{"message":"게시글을 삭제했습니다","data":{"deletedCount":1,"remainingCount":0}}"""
        )
    }
}
