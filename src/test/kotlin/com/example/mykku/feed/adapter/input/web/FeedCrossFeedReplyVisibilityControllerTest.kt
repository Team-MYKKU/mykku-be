package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.HibernateStatisticsDelta
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("옛 교차 답글(부모와 다른 피드에 저장된 답글)은 답글 자신의 피드가 속한 게시판의 공개 상태를 따른다(B-P1)")
class FeedCrossFeedReplyVisibilityControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    private val rows: FeedFixtureRows by lazy { FeedFixtureRows(jdbcTemplate) }
    private lateinit var author: MemberJpaEntity
    private lateinit var tester: MemberJpaEntity
    private lateinit var boards: Map<String, Long>
    private var feedId = 0L
    private var authorParentId = 0L
    private var testerParentId = 0L
    private lateinit var authorReplies: Map<String, Long>
    private lateinit var testerReplies: Map<String, Long>

    @BeforeEach
    fun seed() {
        author = createAndSaveMember(memberId = "xreply01", email = "xreply@example.com", socialId = "xreply")
        tester = createAndSaveMember(memberId = "xtester01", email = "xtester@example.com", socialId = "xtester")
        markTester(tester.id)
        boards = linkedMapOf(SAME_FEED to saveBoard(PUBLIC)) + VISIBILITIES.associateWith { saveBoard(it) }
        feedId = rows.feed(boards.getValue(SAME_FEED), author.id)
        val otherFeeds = VISIBILITIES.associateWith { rows.feed(boards.getValue(it), author.id) }
        authorParentId = rows.comment(feedId, null, author.id)
        testerParentId = rows.comment(feedId, null, tester.id)
        authorReplies = repliesUnder(authorParentId, otherFeeds)
        testerReplies = repliesUnder(testerParentId, otherFeeds)
    }

    @Test
    @DisplayName("댓글 목록 - 비로그인·일반 회원에게는 같은 피드 답글과 공개 게시판의 교차 답글만, 테스터에게는 테스터만 게시판의 교차 답글도 나온다")
    fun `댓글 목록의 답글`() {
        listOf(RestAssured.given(), asMember(author)).forEach { viewer ->
            val response = viewer.get(COMMENTS, feedId)

            assertThat(replyIdsOf(response)).containsExactly(visible(testerReplies), visible(authorReplies))
            assertThat(response.path<List<Int>>("data.comments.replyCount")).containsExactly(2, 2)
        }
        assertThat(replyIdsOf(asMember(tester).get(COMMENTS, feedId)))
            .containsExactly(visibleToTester(testerReplies), visibleToTester(authorReplies))
    }

    @Test
    @DisplayName("댓글 수정 응답 - 일반 회원 작성자의 응답에는 숨김 게시판의 교차 답글이 없고, 테스터 작성자의 응답에는 테스터만 답글이 있다")
    fun `댓글 수정 응답의 답글`() {
        val authorResponse = putComment(author, authorParentId)
        val testerResponse = putComment(tester, testerParentId)

        assertThat(authorResponse.statusCode).isEqualTo(200)
        assertThat(authorResponse.path<List<Int>>("data.replies.id").map { it.toLong() })
            .isEqualTo(visible(authorReplies))
        assertThat(authorResponse.path<Int>("data.replyCount")).isEqualTo(2)
        assertThat(testerResponse.path<List<Int>>("data.replies.id").map { it.toLong() })
            .isEqualTo(visibleToTester(testerReplies))
    }

    @Test
    @DisplayName("숨김 게시판의 교차 답글은 없는 답글과 같다 - 지운 뒤의 목록 응답과 바이트가 같고, 공개 게시판의 교차 답글은 그대로 나온다")
    fun `숨김 교차 답글은 없는 답글과 같은 바이트`() {
        val withHidden = RestAssured.given().get(COMMENTS, feedId).asByteArray()

        deleteComments(hiddenIds(authorReplies) + hiddenIds(testerReplies))
        val withoutHidden = RestAssured.given().get(COMMENTS, feedId)

        assertThat(withHidden).isEqualTo(withoutHidden.asByteArray())
        assertThat(replyIdsOf(withoutHidden)).containsExactly(visible(testerReplies), visible(authorReplies))
    }

    @Test
    @DisplayName("목록 SQL 수 - 숨김 게시판이 있어도 교차 답글이 없으면 지금 수 그대로, 교차 답글이 있으면 교차 답글 피드를 숨김 게시판으로 거르는 1문장만 는다")
    fun `목록 SQL 수`() {
        val withCrossFeed = statements { RestAssured.given().get(COMMENTS, feedId) }

        deleteComments(crossFeedIds(authorReplies) + crossFeedIds(testerReplies))
        val sameFeedOnly = statements { RestAssured.given().get(COMMENTS, feedId) }

        assertThat(sameFeedOnly).isEqualTo(LIST_STATEMENTS)
        assertThat(withCrossFeed).isEqualTo(LIST_STATEMENTS + HIDDEN_FEED_LOOKUP)
    }

    @Test
    @DisplayName("수정 응답 SQL 수 - 교차 답글이 없으면 지금 수 그대로, 있으면 숨김 게시판 id 집합 1문장, 숨김 게시판이 있으면 교차 답글 피드 거르기 1문장이 더 는다")
    fun `수정 응답 SQL 수`() {
        val hiddenBoards = statements { putComment(author, authorParentId) }
        makeAllBoardsPublic()
        val noHiddenBoards = statements { putComment(author, authorParentId) }
        deleteComments(crossFeedIds(authorReplies))
        val sameFeedOnly = statements { putComment(author, authorParentId) }

        assertThat(sameFeedOnly).isEqualTo(UPDATE_STATEMENTS)
        assertThat(noHiddenBoards).isEqualTo(UPDATE_STATEMENTS + HIDDEN_BOARD_IDS)
        assertThat(hiddenBoards).isEqualTo(UPDATE_STATEMENTS + HIDDEN_BOARD_IDS + HIDDEN_FEED_LOOKUP)
    }

    private fun repliesUnder(parentId: Long, otherFeeds: Map<String, Long>): Map<String, Long> =
        linkedMapOf(SAME_FEED to rows.comment(feedId, parentId, tester.id)) +
            VISIBILITIES.associateWith { rows.comment(otherFeeds.getValue(it), parentId, tester.id) }

    private fun visible(replies: Map<String, Long>): List<Long> =
        replies.filterKeys { it in GENERAL_SEES }.values.toList()

    private fun visibleToTester(replies: Map<String, Long>): List<Long> =
        replies.filterKeys { it != PRIVATE }.values.toList()

    private fun hiddenIds(replies: Map<String, Long>): List<Long> =
        replies.filterKeys { it !in GENERAL_SEES }.values.toList()

    private fun crossFeedIds(replies: Map<String, Long>): List<Long> =
        replies.filterKeys { it != SAME_FEED }.values.toList()

    private fun replyIdsOf(response: Response): List<List<Long>> =
        response.path<List<List<Int>>>("data.comments.replies.id").map { ids -> ids.map { it.toLong() } }

    private fun saveBoard(visibility: String): Long {
        val id = createAndSaveBoard(title = "$visibility 게시판").id!!
        jdbcTemplate.update("UPDATE board SET visibility = ? WHERE id = ?", visibility, id)
        return id
    }

    private fun makeAllBoardsPublic() {
        jdbcTemplate.update("UPDATE board SET visibility = 'PUBLIC'")
    }

    private fun deleteComments(ids: List<Long>) {
        ids.forEach { jdbcTemplate.update("DELETE FROM feed_comment WHERE id = ?", it) }
    }

    private fun putComment(member: MemberJpaEntity, commentId: Long): Response =
        asMember(member).contentType(ContentType.JSON).body(mapOf("content" to "고친 댓글")).put(COMMENT, commentId)

    private fun statements(request: () -> Response): Long =
        HibernateStatisticsDelta(entityManagerFactory).statements {
            assertThat(request().statusCode).isEqualTo(200)
        }

    private fun asMember(member: MemberJpaEntity): RequestSpecification =
        RestAssured.given().headers(createAuthHeaders(member.id))

    private companion object {
        const val SAME_FEED = "SAME_FEED"
        const val PRIVATE = "PRIVATE"
        const val TESTER_ONLY = "TESTER_ONLY"
        const val PUBLIC = "PUBLIC"
        val VISIBILITIES = listOf(TESTER_ONLY, PRIVATE, PUBLIC)
        val GENERAL_SEES = setOf(SAME_FEED, PUBLIC)
        const val COMMENTS = "/api/v1/feeds/{feedId}/comments"
        const val COMMENT = "/api/v1/feeds/comments/{commentId}"
        const val LIST_STATEMENTS = 6L
        const val UPDATE_STATEMENTS = 10L
        const val HIDDEN_BOARD_IDS = 1L
        const val HIDDEN_FEED_LOOKUP = 1L
    }
}
