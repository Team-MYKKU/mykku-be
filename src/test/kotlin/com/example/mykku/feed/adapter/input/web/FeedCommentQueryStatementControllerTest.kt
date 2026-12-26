package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.HibernateStatisticsDelta
import io.restassured.RestAssured
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("피드 댓글 목록·댓글 삭제·피드 삭제의 응답과 SQL 수 현재 동작 (MAINT-83 기준)")
class FeedCommentQueryStatementControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var author: MemberJpaEntity
    private lateinit var feed: FeedJpaEntity
    private lateinit var otherFeed: FeedJpaEntity

    @BeforeEach
    fun setUp() {
        author = createAndSaveMember(memberId = "fcstmt", email = "fcstmt@example.com", socialId = "fcstmt")
        val board = createAndSaveBoard()
        feed = saveFeed(board, "목록 피드")
        otherFeed = saveFeed(board, "다른 피드")
    }

    @Test
    @DisplayName("댓글 목록 - 부모 댓글마다 답글이 붙고, 다른 피드에 단 답글도 부모를 따라 나오며 SQL 수는 게시판 공개 판정 1문장만 는다")
    fun `댓글 목록 - 답글 포함`() {
        val first = saveComment(feed, null)
        val second = saveComment(feed, null)
        val reply = saveComment(feed, first)
        val crossFeedReply = saveComment(otherFeed, second)
        listOf(first, second, reply, crossFeedReply).forEachIndexed { minute, comment -> setCreatedAt(comment, minute) }

        lateinit var response: ExtractableResponse<Response>
        val statements = countStatements { response = get("/api/v1/feeds/{feedId}/comments", feed.id!!) }

        assertThat(response.statusCode()).isEqualTo(200)
        val json = response.jsonPath()
        assertThat(json.getList("data.comments.id", Long::class.java)).containsExactly(second.id, first.id)
        val replyIds = json.getList("data.comments.replies.id", List::class.java)
            .map { ids -> ids.map { (it as Number).toLong() } }
        assertThat(replyIds).containsExactly(listOf(crossFeedReply.id!!), listOf(reply.id!!))
        assertThat(json.getLong("data.totalElements")).isEqualTo(2)
        assertThat(statements).isEqualTo(LIST_STATEMENTS)
    }

    @Test
    @DisplayName("댓글 목록 - 없는 피드는 404 FD001이고 SQL 수가 그대로다")
    fun `댓글 목록 - 없는 피드`() {
        lateinit var response: ExtractableResponse<Response>
        val statements = countStatements { response = get("/api/v1/feeds/{feedId}/comments", MISSING_ID) }

        assertThat(response.statusCode()).isEqualTo(404)
        assertThat(response.path<String>("code")).isEqualTo(FeedErrorCode.FEED_NOT_FOUND.code)
        assertThat(statements).isEqualTo(LIST_MISSING_FEED_STATEMENTS)
    }

    @Test
    @DisplayName("관리자 댓글 삭제 - 다른 피드에 단 답글의 답글까지 지우고 SQL 수가 그대로다")
    fun `관리자 댓글 삭제 - 2단계 답글`() {
        val root = saveComment(feed, null)
        val child = saveComment(feed, root)
        saveComment(otherFeed, child)
        val kept = saveComment(feed, null)

        val sessionId = getAdminSessionId()

        lateinit var response: ExtractableResponse<Response>
        val statements = countStatements { response = adminDelete(sessionId, root.id!!) }

        assertThat(response.statusCode()).isEqualTo(200)
        assertThat(feedCommentJpaRepository.findAll().map { it.id }).containsExactly(kept.id)
        assertThat(statements).isEqualTo(COMMENT_DELETE_STATEMENTS)
    }

    @Test
    @DisplayName("피드 삭제 - 그 피드의 댓글만 지우고 SQL 수는 게시판 공개 판정 1문장만 는다")
    fun `피드 삭제 - 댓글 포함`() {
        val root = saveComment(feed, null)
        saveComment(feed, root)
        val kept = saveComment(otherFeed, null)

        lateinit var response: ExtractableResponse<Response>
        val statements = countStatements { response = delete("/api/v1/feeds/{feedId}", feed.id!!) }

        assertThat(response.statusCode()).isEqualTo(200)
        assertThat(feedCommentJpaRepository.findAll().map { it.id }).containsExactly(kept.id)
        assertThat(statements).isEqualTo(FEED_DELETE_STATEMENTS)
    }

    private fun countStatements(action: () -> Unit): Long =
        HibernateStatisticsDelta(entityManagerFactory).statements(action)

    private fun setCreatedAt(comment: FeedCommentJpaEntity, minute: Int) {
        jdbcTemplate.update(
            "UPDATE feed_comment SET created_at = ? WHERE id = ?",
            java.time.LocalDateTime.of(2026, 1, 15, 9, minute),
            comment.id
        )
    }

    private fun get(path: String, id: Long): ExtractableResponse<Response> =
        RestAssured.given().`when`().get(path, id).then().extract()

    private fun adminDelete(sessionId: String, commentId: Long): ExtractableResponse<Response> =
        RestAssured.given()
            .sessionId(sessionId)
            .`when`()
            .delete("/admin/api/v1/feed-comments/{commentId}", commentId)
            .then()
            .extract()

    private fun delete(path: String, id: Long): ExtractableResponse<Response> =
        RestAssured.given()
            .header("Authorization", getBearerToken(author.id))
            .`when`()
            .delete(path, id)
            .then()
            .extract()

    private fun saveFeed(board: BoardJpaEntity, title: String) =
        feedJpaRepository.save(FeedJpaEntity(title = title, content = "내용", board = board, member = author))

    private fun saveComment(target: FeedJpaEntity, parent: FeedCommentJpaEntity?): FeedCommentJpaEntity =
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "댓글", feed = target, member = author, parentComment = parent)
        )

    private companion object {
        const val MISSING_ID = 999_999L
        const val BOARD_VISIBILITY_LOOKUP = 1L
        const val LIST_STATEMENTS = 5L + BOARD_VISIBILITY_LOOKUP
        const val LIST_MISSING_FEED_STATEMENTS = 1L
        const val COMMENT_DELETE_STATEMENTS = 8L
        const val FEED_DELETE_STATEMENTS = 12L + BOARD_VISIBILITY_LOOKUP
    }
}
