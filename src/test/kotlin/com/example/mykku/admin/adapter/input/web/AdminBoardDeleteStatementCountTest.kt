package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.HibernateStatisticsDelta
import com.example.mykku.util.SqlShapes
import io.restassured.RestAssured
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName(
    "게시판 삭제(feedAction=DELETE)의 문장 - 글 행을 id 순으로 하나씩 잠근 뒤(BUG-20 교차 리뷰) 지금처럼 글 id 순으로 글마다 " +
        "지우고, 글마다 댓글 좋아요·좋아요·태그·이미지는 SELECT 1·DELETE 1이다 (P39-② MAINT-43. BUG-49 게시판 단위 일괄 " +
        "삭제는 결과가 달라져 하지 않는다)"
)
class AdminBoardDeleteStatementCountTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    private val rows: FeedFixtureRows by lazy { FeedFixtureRows(jdbcTemplate) }
    private lateinit var members: FeedFixtureRows.Members
    private lateinit var contests: FeedFixtureRows.Contests
    private lateinit var adminSession: String

    @BeforeEach
    fun setUp() {
        adminSession = getAdminSessionId()
        val author = createAndSaveMember(memberId = "countauthor", email = "author@example.com", socialId = "author")
        val liker = createAndSaveMember(memberId = "countliker", email = "liker@example.com", socialId = "liker")
        members = FeedFixtureRows.Members(author.id, liker.id)
        contests = rows.contests()
    }

    @Test
    @DisplayName(
        "딸린 행이 모두 있는 글이 1개면 25문장, 3개면 67문장(글 행 잠금 SELECT가 글마다 하나. 교차 리뷰 전 24·64, P39-② 전 " +
            "32·88)이고 문장 순서와 쓰기 문장이 글마다 같다"
    )
    fun `글 수에 따른 문장`() {
        val one = measure(saveBoard(1))
        val three = measure(saveBoard(3))

        assertThat(one.statements to three.statements).isEqualTo(25L to 67L)
        assertThat(one.shapes).containsExactlyElementsOf(expectedShapes(1))
        assertThat(three.shapes).containsExactlyElementsOf(expectedShapes(3))
        assertThat(one.writes).containsExactlyElementsOf(expectedWrites(1))
        assertThat(three.writes).containsExactlyElementsOf(expectedWrites(3))
    }

    private fun measure(boardId: Long): Measured {
        var statements = 0L
        val sqls = SqlShapes.capture {
            statements = HibernateStatisticsDelta(entityManagerFactory).statements {
                RestAssured.given().sessionId(adminSession).urlEncodingEnabled(false)
                    .delete("/admin/api/v1/boards/$boardId?feedAction=DELETE")
                    .then().statusCode(200)
            }
        }
        return Measured(statements, SqlShapes.shapes(sqls), SqlShapes.writes(sqls))
    }

    private fun saveBoard(feeds: Int): Long {
        val boardId = requirePersistedId(createAndSaveBoard(title = "게시판$feeds").id, "BoardJpaEntity")
        repeat(feeds) { rows.tree(boardId, members, contests, "b$feeds-$it") }
        return boardId
    }

    private fun expectedShapes(feeds: Int): List<String> =
        HEAD_SHAPES + List(feeds) { "select feed" } + (0 until feeds).flatMap { feedShapes(first = it == 0) } +
            "delete feed" + "delete board"

    private fun feedShapes(first: Boolean): List<String> =
        FEED_READ_SHAPES + (if (first) emptyList() else listOf("delete feed")) + FEED_WRITE_SHAPES

    private fun expectedWrites(feeds: Int): List<String> =
        (0 until feeds).flatMap { (if (it == 0) emptyList() else listOf(DELETE_FEED)) + FEED_WRITES } +
            DELETE_FEED + "delete from board where id=?"

    private data class Measured(val statements: Long, val shapes: List<String>, val writes: List<String>)

    private companion object {
        const val DELETE_FEED = "delete from feed where id=?"
        const val DELETE_COMMENT = "delete from feed_comment where id=?"
        const val DELETE_PARTICIPATION = "delete from contest_participation where id=?"
        val HEAD_SHAPES = listOf("select feed", "select board", "select feed")
        val FEED_READ_SHAPES = listOf("select feed_image", "select like_feed_comment", "select feed_comment")
        val FEED_WRITE_SHAPES = listOf(
            "delete like_feed_comment", "delete feed_comment", "delete feed_comment", "delete feed_comment",
            "delete feed_comment", "select like_feed", "select contest_participation", "select contest_winner",
            "select feed_tag", "delete like_feed", "delete contest_winner", "delete contest_participation",
            "delete contest_participation", "delete feed_tag", "delete feed_image", "update board"
        )
        val FEED_WRITES = listOf(
            "delete /*+ index(like_feed_comment primary) */ from like_feed_comment where id in (?)",
            DELETE_COMMENT, DELETE_COMMENT, DELETE_COMMENT, DELETE_COMMENT,
            "delete /*+ index(like_feed primary) */ from like_feed where id in (?)",
            "delete from contest_winner where id=?", DELETE_PARTICIPATION, DELETE_PARTICIPATION,
            "delete /*+ index(feed_tag primary) */ from feed_tag where id in (?)",
            "delete /*+ index(feed_image primary) */ from feed_image where id in (?)",
            "update board set pinned_feed_id = null where pinned_feed_id = ?"
        )
    }
}
