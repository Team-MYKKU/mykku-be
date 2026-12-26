package com.example.mykku.feed.adapter.input.web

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
    "피드 삭제의 문장 - 댓글 좋아요·좋아요·태그·이미지는 행 수와 관계없이 테이블마다 SELECT 1·DELETE 1이고, 각 SELECT는 " +
        "지금처럼 첫 쓰기 앞(이미지·댓글 좋아요·댓글)이나 댓글 삭제와 좋아요 삭제 사이(좋아요·참여·태그)에 있고 삭제 순서는 " +
        "지금과 같다 (P39-② MAINT-43, 교차 리뷰)"
)
class FeedDeleteStatementCountTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    private val rows: FeedFixtureRows by lazy { FeedFixtureRows(jdbcTemplate) }
    private var boardId = 0L
    private var authorId = 0L
    private lateinit var likerIds: List<Long>

    @BeforeEach
    fun setUp() {
        authorId = createAndSaveMember(memberId = "countauthor", email = "author@example.com", socialId = "author").id
        likerIds = (1..LIKERS).map { saveLiker(it) }
        boardId = requirePersistedId(createAndSaveBoard().id, "BoardJpaEntity")
    }

    @Test
    @DisplayName(
        "딸린 행이 1개씩이든 3개씩이든 문장과 순서가 같고, 댓글 좋아요·좋아요·태그·이미지는 PRIMARY 인덱스를 지정한 " +
            "단일 테이블 IN DELETE 하나씩이며 댓글·피드는 지금처럼 행마다, 고정 해제는 지금처럼 피드 하나로 지운다"
    )
    fun `행 수와 관계없는 문장 수`() {
        val one = measure(saveFeed(likerIds.take(1)))
        val three = measure(saveFeed(likerIds))

        assertThat(three).isEqualTo(one)
        assertThat(one.statements).isEqualTo(EXPECTED_STATEMENTS)
        assertThat(one.shapes).containsExactlyElementsOf(EXPECTED_SHAPES)
        assertThat(one.writes).containsExactlyElementsOf(EXPECTED_WRITES)
    }

    private fun measure(feedId: Long): Measured {
        var statements = 0L
        val sqls = SqlShapes.capture {
            statements = HibernateStatisticsDelta(entityManagerFactory).statements {
                RestAssured.given().headers(createAuthHeaders(authorId))
                    .delete("/api/v1/feeds/{feedId}", feedId)
                    .then().statusCode(200)
            }
        }
        return Measured(statements, SqlShapes.shapes(sqls), SqlShapes.writes(sqls))
    }

    private fun saveFeed(likers: List<Long>): Long {
        val feedId = rows.feed(boardId, authorId)
        val root = rows.comment(feedId, null, authorId)
        rows.comment(feedId, root, authorId)
        likers.forEachIndexed { index, liker ->
            rows.commentLike(root, liker)
            rows.feedLike(feedId, liker)
            rows.tag(feedId, "태그$index")
            rows.image(feedId, "count-$feedId-$index.jpg")
        }
        return feedId
    }

    private fun saveLiker(index: Int): Long =
        createAndSaveMember(memberId = "countliker$index", email = "liker$index@example.com", socialId = "l$index").id

    private data class Measured(val statements: Long, val shapes: List<String>, val writes: List<String>)

    private companion object {
        const val LIKERS = 3
        const val EXPECTED_STATEMENTS = 17L
        val EXPECTED_SHAPES = listOf(
            "select member", "select feed", "select board", "select feed_image", "select like_feed_comment",
            "select feed_comment",
            "delete like_feed_comment", "delete feed_comment", "delete feed_comment",
            "select like_feed", "select contest_participation", "select feed_tag", "delete like_feed",
            "delete feed_tag", "delete feed_image", "update board", "delete feed"
        )
        val EXPECTED_WRITES = listOf(
            "delete /*+ index(like_feed_comment primary) */ from like_feed_comment where id in (?)",
            "delete from feed_comment where id=?",
            "delete from feed_comment where id=?",
            "delete /*+ index(like_feed primary) */ from like_feed where id in (?)",
            "delete /*+ index(feed_tag primary) */ from feed_tag where id in (?)",
            "delete /*+ index(feed_image primary) */ from feed_image where id in (?)",
            "update board set pinned_feed_id = null where pinned_feed_id = ?",
            "delete from feed where id=?"
        )
    }
}
