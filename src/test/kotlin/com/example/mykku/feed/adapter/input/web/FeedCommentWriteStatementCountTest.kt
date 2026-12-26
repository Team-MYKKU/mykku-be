package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.HibernateStatisticsDelta
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.env.Environment
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("피드 댓글 작성·수정의 SQL 수와 수정 뒤 DB 행 (P34-③ MAINT-38)")
class FeedCommentWriteStatementCountTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var environment: Environment

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var author: MemberJpaEntity
    private lateinit var feed: FeedJpaEntity
    private lateinit var parent: FeedCommentJpaEntity
    private lateinit var reply: FeedCommentJpaEntity

    private val osivOn: Boolean by lazy {
        environment.getProperty("spring.jpa.open-in-view", Boolean::class.java, true)
    }

    @BeforeEach
    fun setUpFixture() {
        author = createAndSaveMember(memberId = "fcwrite", email = "fcwrite@example.com", socialId = "fcwrite")
        feed = feedJpaRepository.save(
            FeedJpaEntity(title = "SQL 피드", content = "내용", board = createAndSaveBoard(), member = author)
        )
        parent = saveComment(null)
        reply = saveComment(parent)
        jdbcTemplate.update("UPDATE feed_comment SET created_at = ? WHERE id = ?", CREATED_AT, reply.id)
    }

    @Test
    @DisplayName("작성(최상위·답글)·답글 수정(다른 내용·같은 내용)의 SQL 수")
    fun `피드 댓글 쓰기 SQL 수`() {
        val actual = linkedMapOf(
            "최상위 작성" to statements { post(null) },
            "답글 작성" to statements { post(parent.id) },
            "다른 내용 수정" to statements { put("다른 내용") },
            "같은 내용 수정" to statements { put("다른 내용") }
        )

        assertThat(actual).containsExactlyEntriesOf(if (osivOn) EXPECTED_OSIV_ON else EXPECTED_OSIV_OFF)
    }

    @Test
    @DisplayName("답글 수정 뒤 DB 행은 content만 바뀌고 created_at·피드·작성자·부모·좋아요 수는 그대로다")
    fun `답글 수정 뒤 DB 행`() {
        val before = row()

        assertThat(put("수정된 답글").statusCode).isEqualTo(200)

        val after = row()
        assertThat(after["content"]).isEqualTo("수정된 답글")
        assertThat(after - "content" - "updated_at").isEqualTo(before - "content" - "updated_at")
        assertThat(after["created_at"]).isEqualTo(CREATED_AT)
    }

    private fun row(): Map<String, Any?> = jdbcTemplate.queryForMap(
        "SELECT content, created_at, updated_at, feed_id, member_id, parent_comment_id, like_count " +
            "FROM feed_comment WHERE id = ?",
        reply.id
    ).mapValues { (_, value) -> (value as? java.sql.Timestamp)?.toLocalDateTime() ?: value }

    private fun statements(request: () -> Response): Long =
        HibernateStatisticsDelta(entityManagerFactory).statements {
            assertThat(request().statusCode).isEqualTo(200)
        }

    private fun post(parentId: Long?): Response =
        authorized().contentType(ContentType.JSON).body(CreateFeedCommentRequest("새 댓글", parentId))
            .post("/api/v1/feeds/{feedId}/comments", feed.id)

    private fun put(content: String): Response =
        authorized().contentType(ContentType.JSON).body(UpdateFeedCommentRequest(content))
            .put("/api/v1/feeds/comments/{commentId}", reply.id)

    private fun authorized() = RestAssured.given().headers(createAuthHeaders(author.id))

    private fun saveComment(parentComment: FeedCommentJpaEntity?): FeedCommentJpaEntity =
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "댓글", feed = feed, member = author, parentComment = parentComment)
        )

    private companion object {
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 15, 9, 0)
        const val VISIBILITY_LOOKUP = 1L
        const val ACTIVITY_OUTBOX = 2L
        val EXPECTED_OSIV_ON = linkedMapOf(
            "최상위 작성" to 13L + VISIBILITY_LOOKUP + ACTIVITY_OUTBOX,
            "답글 작성" to 13L + VISIBILITY_LOOKUP + ACTIVITY_OUTBOX,
            "다른 내용 수정" to 8L + VISIBILITY_LOOKUP,
            "같은 내용 수정" to 8L + VISIBILITY_LOOKUP
        )
        val EXPECTED_OSIV_OFF = linkedMapOf(
            "최상위 작성" to 13L + VISIBILITY_LOOKUP + ACTIVITY_OUTBOX,
            "답글 작성" to 13L + VISIBILITY_LOOKUP + ACTIVITY_OUTBOX,
            "다른 내용 수정" to 8L + VISIBILITY_LOOKUP,
            "같은 내용 수정" to 8L + VISIBILITY_LOOKUP
        )
    }
}
