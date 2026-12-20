package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import io.restassured.RestAssured
import io.restassured.http.ContentType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("피드 댓글 수정 응답 시각의 출처 현재 동작 통합 테스트")
class FeedCommentUpdateTimeSourceControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName(
        "현재 동작: 댓글 수정 응답의 createdAt은 저장돼 있던 값이고, updatedAt은 저장돼 있던 값이 아니라 " +
            "요청 처리 중의 서버 시각(도메인 수정 사본의 now())이다"
    )
    fun `현재 동작 - 댓글 수정 응답 updatedAt은 도메인 수정 사본의 now()다`() {
        val author = createAndSaveMember(memberId = "fctimesrc", email = "fctimesrc@example.com")
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "시각 피드", content = "내용", member = author, board = createAndSaveBoard())
        )
        val comment = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "기존 댓글", feed = feed, member = author)
        )
        val commentId = requirePersistedId(comment.id, "FeedCommentJpaEntity")
        jdbcTemplate.update(UPDATE_COMMENT_TIMES, STORED_CREATED_AT, STORED_UPDATED_AT, commentId)

        val before = LocalDateTime.now()
        val response = RestAssured.given()
            .headers(createAuthHeaders(author.id))
            .contentType(ContentType.JSON)
            .body(mapOf("content" to "수정한 댓글"))
            .`when`()
            .put("/api/v1/feeds/comments/{commentId}", commentId)
            .then()
            .statusCode(200)
            .extract()
            .jsonPath()
        val after = LocalDateTime.now()

        val respondedUpdatedAt = LocalDateTime.parse(response.getString("data.updatedAt"))
        assertThat(LocalDateTime.parse(response.getString("data.createdAt"))).isEqualTo(STORED_CREATED_AT)
        assertThat(respondedUpdatedAt).isBetween(before, after)
        assertThat(storedUpdatedAt(commentId)).isAfter(STORED_UPDATED_AT)
    }

    private fun storedUpdatedAt(commentId: Long): LocalDateTime =
        jdbcTemplate.queryForObject(SELECT_UPDATED_AT, LocalDateTime::class.java, commentId)!!

    private companion object {
        const val UPDATE_COMMENT_TIMES = "UPDATE feed_comment SET created_at = ?, updated_at = ? WHERE id = ?"
        const val SELECT_UPDATED_AT = "SELECT updated_at FROM feed_comment WHERE id = ?"
        val STORED_CREATED_AT: LocalDateTime = LocalDateTime.of(2001, 2, 1, 10, 0, 0, 340_000_000)
        val STORED_UPDATED_AT: LocalDateTime = LocalDateTime.of(2001, 3, 1, 11, 0, 0, 120_000_000)
    }
}
