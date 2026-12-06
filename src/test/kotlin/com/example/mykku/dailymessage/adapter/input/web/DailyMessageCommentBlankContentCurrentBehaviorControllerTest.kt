package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate

@DisplayName("현재 동작 - 하루 덕담 댓글은 빈 문자열·공백만 있는 내용도 작성·수정 모두 200으로 저장한다 (BUG-58)")
class DailyMessageCommentBlankContentCurrentBehaviorControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var author: MemberJpaEntity

    private lateinit var dailyMessage: DailyMessageJpaEntity

    @BeforeEach
    fun setUpDailyMessage() {
        author = createAndSaveMember()
        dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "댓글 덕담", content = "댓글 덕담 내용", date = LocalDate.of(2025, 12, 31))
        )
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["", "   ", "\n", "\t"])
    fun `현재 동작 - 빈 문자열이나 공백만 있는 하루 덕담 댓글을 작성하면 200이고 받은 내용 그대로 저장된다`(content: String) {
        val response = RestAssured.given()
            .headers(createAuthHeaders(author.id))
            .contentType(ContentType.JSON)
            .body(mapOf("content" to content))
            .post("/api/v1/daily-messages/{dailyMessageId}/comments", dailyMessage.id)

        assertSaved(response, content)
        assertThat(storedContent(response.path<Int>("data.id").toLong())).isEqualTo(content)
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["", "   ", "\n", "\t"])
    fun `현재 동작 - 하루 덕담 댓글을 빈 문자열이나 공백만으로 수정하면 200이고 받은 내용 그대로 저장된다`(content: String) {
        val comment = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(content = "원래 댓글", dailyMessage = dailyMessage, member = author)
        )

        val response = RestAssured.given()
            .headers(createAuthHeaders(author.id))
            .contentType(ContentType.JSON)
            .body(mapOf("content" to content))
            .put("/api/v1/daily-messages/comments/{commentId}", comment.id)

        assertSaved(response, content)
        assertThat(storedContent(comment.id!!)).isEqualTo(content)
    }

    private fun assertSaved(response: Response, content: String) {
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<String>("data.content")).isEqualTo(content)
    }

    private fun storedContent(commentId: Long): String? = jdbcTemplate.queryForObject(
        "SELECT content FROM daily_message_comment WHERE id = ?", String::class.java, commentId
    )
}
