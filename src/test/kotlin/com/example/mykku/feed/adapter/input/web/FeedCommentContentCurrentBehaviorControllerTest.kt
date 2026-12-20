package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("현재 동작 - 피드 댓글은 빈 문자열·공백만 있는 내용도 저장하고, 1000자까지 200이며 1001자는 400 FD105다 (BUG-58)")
class FeedCommentContentCurrentBehaviorControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var author: MemberJpaEntity

    private lateinit var feed: FeedJpaEntity

    @BeforeEach
    fun setUpFeed() {
        author = createAndSaveMember()
        feed = feedJpaRepository.save(
            FeedJpaEntity(title = "댓글 피드", content = "댓글 피드 본문", member = author, board = createAndSaveBoard())
        )
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["", "   ", "\n", "\t"])
    fun `현재 동작 - 빈 문자열이나 공백만 있는 댓글을 작성하면 200이고 받은 내용 그대로 저장된다`(content: String) {
        val response = create(content)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<String>("data.content")).isEqualTo(content)
        assertThat(storedContent(response.path<Int>("data.id").toLong())).isEqualTo(content)
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["", "   ", "\n", "\t"])
    fun `현재 동작 - 댓글 내용을 빈 문자열이나 공백만으로 수정하면 200이고 받은 내용 그대로 저장된다`(content: String) {
        val commentId = saveComment()

        val response = update(commentId, content)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<String>("data.content")).isEqualTo(content)
        assertThat(storedContent(commentId)).isEqualTo(content)
    }

    @Test
    fun `현재 동작 - 1000자 댓글 작성과 수정은 200이고 그대로 저장된다`() {
        val created = create(MAX_CONTENT)
        val commentId = saveComment()

        assertThat(created.statusCode).isEqualTo(200)
        assertThat(storedContent(created.path<Int>("data.id").toLong())).isEqualTo(MAX_CONTENT)
        assertThat(update(commentId, MAX_CONTENT).statusCode).isEqualTo(200)
        assertThat(storedContent(commentId)).isEqualTo(MAX_CONTENT)
    }

    @Test
    fun `현재 동작 - 1001자 댓글 작성은 400 FD105이고 댓글 행이 생기지 않는다`() {
        assertContentTooLong(create(TOO_LONG_CONTENT))

        assertThat(feedCommentJpaRepository.count()).isZero()
    }

    @Test
    fun `현재 동작 - 1001자로 댓글을 수정하면 400 FD105이고 내용이 그대로다`() {
        val commentId = saveComment()

        assertContentTooLong(update(commentId, TOO_LONG_CONTENT))

        assertThat(storedContent(commentId)).isEqualTo(ORIGINAL_CONTENT)
    }

    private fun create(content: String): Response =
        RestAssured.given()
            .headers(createAuthHeaders(author.id))
            .contentType(ContentType.JSON)
            .body(mapOf("content" to content))
            .post("/api/v1/feeds/{feedId}/comments", feed.id)

    private fun update(commentId: Long, content: String): Response =
        RestAssured.given()
            .headers(createAuthHeaders(author.id))
            .contentType(ContentType.JSON)
            .body(mapOf("content" to content))
            .put("/api/v1/feeds/comments/{commentId}", commentId)

    private fun saveComment(): Long = feedCommentJpaRepository.save(
        FeedCommentJpaEntity(content = ORIGINAL_CONTENT, feed = feed, member = author)
    ).id!!

    private fun storedContent(commentId: Long): String? =
        jdbcTemplate.queryForObject("SELECT content FROM feed_comment WHERE id = ?", String::class.java, commentId)

    private fun assertContentTooLong(response: Response) {
        val error = FeedErrorCode.FEED_COMMENT_CONTENT_TOO_LONG
        response.then()
            .statusCode(error.status.value())
            .body("code", equalTo(error.code))
            .body("message", equalTo(error.message))
    }

    private companion object {
        const val ORIGINAL_CONTENT = "원래 댓글"
        val MAX_CONTENT = "가".repeat(1000)
        val TOO_LONG_CONTENT = "가".repeat(1001)
    }
}
