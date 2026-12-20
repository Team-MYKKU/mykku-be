package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.FeedTree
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
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName(
    "게시판 삭제(feedAction=DELETE)의 지우는 행·남는 행·응답 바이트·커밋 뒤 이미지 정리와 " +
        "피드를 넘나드는 답글의 409 C302 기준 (P39-② BUG-49)"
)
class AdminBoardDeleteFeedsResultTest : BaseControllerTest() {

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
        val author = createAndSaveMember(memberId = "boardauthor", email = "author@example.com", socialId = "author")
        val liker = createAndSaveMember(memberId = "boardliker", email = "liker@example.com", socialId = "liker")
        members = FeedFixtureRows.Members(author.id, liker.id)
        otherBoardId = requirePersistedId(createAndSaveBoard(title = "남는 게시판").id, "BoardJpaEntity")
        boardId = requirePersistedId(createAndSaveBoard(title = "지울 게시판", logo = BOARD_LOGO).id, "BoardJpaEntity")
        contests = rows.contests()
    }

    @Test
    @DisplayName(
        "게시판 글과 그 댓글·답글(같은 피드 2단계, 작은 id 피드에서 큰 id 피드 댓글에 단 답글, 피드를 내려가는 다단계, " +
            "다른 게시판 댓글에 단 답글)·좋아요·태그·이미지·콘테스트 기록과 게시판·게시판 즐겨찾기를 지우고 " +
            "이 게시판 글을 가리키는 다른 게시판 고정을 풀며, 다른 게시판 행과 알림·신고는 남기고 응답 바이트와 이미지 정리가 지금과 같다"
    )
    fun `게시판 삭제 결과`() {
        val fixture = saveBoardFixture()
        val before = TableSnapshot.take(jdbcTemplate)

        val response = deleteBoard()

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.contentType).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(SUCCESS_BODY)
        TableSnapshot.take(jdbcTemplate).assertSameAs(fixture.expectedAfter(before))
        assertThat(cleanupCalls()).containsExactly(fixture.trees.flatMap { it.imageUrls } + BOARD_LOGO)
    }

    @Test
    @DisplayName("큰 id 피드의 답글이 작은 id 피드 댓글을 부모로 두면 409 C302 바이트이고 모든 행이 남으며 이미지 정리를 하지 않는다")
    fun `큰 id 피드의 답글이면 409`() {
        val fixture = saveBoardFixture()
        rows.comment(fixture.trees.last().feedId, fixture.trees.first().comments.root, members.liker)

        assertConflictKeepsEverything()
    }

    @ParameterizedTest(name = "다른 게시판 글을 {0} 만든 경우")
    @ValueSource(strings = ["먼저", "나중에"])
    @DisplayName("다른 게시판 글의 답글이 이 게시판 댓글을 부모로 두면 그 글의 id와 관계없이 409 C302 바이트이고 모든 행이 남는다")
    fun `다른 게시판 글의 답글이면 409`(order: String) {
        val earlier = rows.feed(otherBoardId, members.author)
        val fixture = saveBoardFixture()
        val outsideFeed = if (order == "먼저") earlier else rows.feed(otherBoardId, members.author)
        rows.comment(outsideFeed, fixture.trees.last().comments.nested, members.liker)

        assertConflictKeepsEverything()
    }

    @Test
    @DisplayName("작은 id 피드 댓글 → 큰 id 피드 답글 → 작은 id 피드 답글로 피드를 넘나드는 다단계 답글은 409 C302 바이트이고 모든 행이 남는다")
    fun `피드를 올라가는 다단계 답글이면 409`() {
        val fixture = saveBoardFixture()
        val (first, second) = fixture.trees
        val top = rows.comment(first.feedId, null, members.author)
        val middle = rows.comment(second.feedId, top, members.liker)
        rows.comment(first.feedId, middle, members.author)

        assertConflictKeepsEverything()
    }

    private fun assertConflictKeepsEverything() {
        val before = TableSnapshot.take(jdbcTemplate)

        ErrorResponseBytes.assertExact(deleteBoard(), CommonErrorCode.DATA_INTEGRITY_VIOLATION)
        TableSnapshot.take(jdbcTemplate).assertSameAs(before)
        assertThat(cleanupCalls()).isEmpty()
    }

    private fun saveBoardFixture(): BoardFixture {
        val outside = rows.tree(otherBoardId, members, contests, "outside")
        val first = rows.tree(boardId, members, contests, "first")
        val second = rows.tree(boardId, members, contests, "second")
        val empty = rows.feed(boardId, members.author)
        val crossReplies = saveAllowedCrossReplies(first, second, outside)
        rows.pin(boardId, first.feedId)
        rows.pin(otherBoardId, second.feedId)
        saveReferences(first, second)
        return BoardFixture(listOf(first, second), empty, crossReplies, rows.boardLike(boardId, members.liker))
    }

    private fun saveAllowedCrossReplies(first: FeedTree, second: FeedTree, outside: FeedTree): List<Long> {
        val toLaterFeed = rows.comment(first.feedId, second.comments.root, members.liker)
        val toOtherBoard = rows.comment(second.feedId, outside.comments.root, members.liker)
        val top = rows.comment(second.feedId, null, members.author)
        val middle = rows.comment(first.feedId, top, members.liker)
        val bottom = rows.comment(first.feedId, middle, members.author)
        return listOf(toLaterFeed, toOtherBoard, top, middle, bottom)
    }

    private fun saveReferences(first: FeedTree, second: FeedTree) {
        rows.feedNotification(members.author, first.feedId)
        rows.report(members.liker, "FEED", second.feedId)
        rows.report(members.liker, "FEED_COMMENT", first.comments.root)
        rows.boardLike(otherBoardId, members.liker)
    }

    private fun deleteBoard(): Response =
        RestAssured.given().sessionId(adminSession).urlEncodingEnabled(false)
            .delete("/admin/api/v1/boards/$boardId?feedAction=DELETE")

    private fun cleanupCalls(): List<List<String>> {
        awaitImageCleanup()
        return testImageUploadService.deleteAllCalls.map { it.urls }
    }

    private inner class BoardFixture(
        val trees: List<FeedTree>,
        val emptyFeed: Long,
        val crossReplies: List<Long>,
        val boardLike: Long
    ) {
        fun expectedAfter(before: TableSnapshot): TableSnapshot =
            trees.fold(before) { snapshot, tree -> snapshot.withoutRows(tree.rowIds()) }
                .withoutRows("feed", listOf(emptyFeed))
                .withoutRows("feed_comment", crossReplies)
                .withoutRows("like_board", listOf(boardLike))
                .withoutRows("board", listOf(boardId))
                .withValue("board", otherBoardId, "pinned_feed_id", null)
    }

    private companion object {
        const val BOARD_LOGO = "https://test-bucket.s3.amazonaws.com/board-logos/deleted.png"
        const val SUCCESS_BODY = """{"message":"게시판이 삭제되었습니다","data":null}"""
    }
}
