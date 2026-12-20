package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.HibernateStatisticsDelta
import io.restassured.RestAssured
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate

@DisplayName("관리자 댓글 삭제의 하위 댓글·좋아요 삭제 결과와 SQL 수 (P34-④ MAINT-01)")
class AdminCommentSubtreeDeleteTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var author: MemberJpaEntity

    @BeforeEach
    fun setUpAuthor() {
        author = createAndSaveMember(memberId = "subtree", email = "subtree@example.com", socialId = "subtree")
    }

    @Test
    @DisplayName("피드 - 3단 하위 댓글과 다른 피드에 단 답글까지 지우고 좋아요도 지우며, 다른 댓글과 그 좋아요는 남는다")
    fun `피드 댓글 하위 트리 삭제`() {
        val feed = saveFeed("피드")
        val otherFeed = saveFeed("다른 피드")
        val root = saveFeedComment(feed, null)
        val reply = saveFeedComment(feed, root)
        val nested = saveFeedComment(feed, reply)
        val crossFeed = saveFeedComment(otherFeed, root)
        val sibling = saveFeedComment(feed, null)
        listOf(root, reply, nested, crossFeed, sibling).forEach { likeFeedComment(it.id!!) }

        val statements = statements("/admin/api/v1/feed-comments/{commentId}", root.id!!)

        assertThat(feedCommentJpaRepository.findAll().map { it.id }).containsExactly(sibling.id)
        assertThat(likedIds("like_feed_comment", "feed_comment_id")).containsExactly(sibling.id)
        assertThat(statements).isEqualTo(FEED_TREE_STATEMENTS)
    }

    @Test
    @DisplayName("피드 - 답글을 지우면 그 아래만 지우고 부모 댓글은 남는다")
    fun `피드 답글 삭제는 부모를 남긴다`() {
        val feed = saveFeed("피드")
        val root = saveFeedComment(feed, null)
        val reply = saveFeedComment(feed, root)
        saveFeedComment(feed, reply)

        val statements = statements("/admin/api/v1/feed-comments/{commentId}", reply.id!!)

        assertThat(feedCommentJpaRepository.findAll().map { it.id }).containsExactly(root.id)
        assertThat(statements).isEqualTo(FEED_REPLY_STATEMENTS)
    }

    @Test
    @DisplayName("덕담 - 3단 하위 댓글까지 지우고 좋아요도 지우며, 다른 댓글과 그 좋아요는 남는다")
    fun `덕담 댓글 하위 트리 삭제`() {
        val dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "덕담", content = "내용", date = LocalDate.now())
        )
        val root = saveDailyMessageComment(dailyMessage, null)
        val reply = saveDailyMessageComment(dailyMessage, root)
        val secondReply = saveDailyMessageComment(dailyMessage, root)
        val nested = saveDailyMessageComment(dailyMessage, reply)
        val sibling = saveDailyMessageComment(dailyMessage, null)
        listOf(root, reply, secondReply, nested, sibling).forEach { likeDailyMessageComment(it.id!!) }

        val statements = statements("/admin/api/v1/daily-message-comments/{commentId}", root.id!!)

        assertThat(dailyMessageCommentJpaRepository.findAll().map { it.id }).containsExactly(sibling.id)
        assertThat(likedIds("like_daily_message_comment", "daily_message_comment_id")).containsExactly(sibling.id)
        assertThat(statements).isEqualTo(DAILY_TREE_STATEMENTS)
    }

    private fun statements(path: String, commentId: Long): Long {
        val sessionId = getAdminSessionId()
        return HibernateStatisticsDelta(entityManagerFactory).statements {
            RestAssured.given().sessionId(sessionId).delete(path, commentId).then().statusCode(200)
        }
    }

    private fun saveFeed(title: String): FeedJpaEntity = feedJpaRepository.save(
        FeedJpaEntity(title = title, content = "내용", board = createAndSaveBoard(), member = author)
    )

    private fun saveFeedComment(feed: FeedJpaEntity, parent: FeedCommentJpaEntity?): FeedCommentJpaEntity =
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "댓글", feed = feed, member = author, parentComment = parent)
        )

    private fun saveDailyMessageComment(
        dailyMessage: DailyMessageJpaEntity,
        parent: DailyMessageCommentJpaEntity?
    ): DailyMessageCommentJpaEntity = dailyMessageCommentJpaRepository.save(
        DailyMessageCommentJpaEntity(
            content = "댓글",
            dailyMessage = dailyMessage,
            member = author,
            parentComment = parent
        )
    )

    private fun likeFeedComment(commentId: Long) {
        jdbcTemplate.update(
            "INSERT INTO like_feed_comment (member_id, feed_comment_id, created_at, updated_at) " +
                "VALUES (?, ?, NOW(), NOW())",
            author.id,
            commentId
        )
    }

    private fun likeDailyMessageComment(commentId: Long) {
        jdbcTemplate.update(
            "INSERT INTO like_daily_message_comment (member_id, daily_message_comment_id, created_at, updated_at) " +
                "VALUES (?, ?, NOW(), NOW())",
            author.id,
            commentId
        )
    }

    private fun likedIds(table: String, column: String): List<Long> =
        jdbcTemplate.queryForList("SELECT $column FROM $table", Long::class.java).filterNotNull()

    private companion object {
        const val FEED_TREE_STATEMENTS = 12L
        const val FEED_REPLY_STATEMENTS = 6L
        const val DAILY_TREE_STATEMENTS = 7L
    }
}
