package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.Jackson2Mappers
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("현재 동작 - 피드 수정은 빈 제목·공백만 있는 내용을 검사 없이 저장하고, 같은 값의 피드 작성은 400 C101이다 (BUG-21)")
class FeedBlankUpdateCurrentBehaviorControllerTest : BaseControllerTest() {

    private val objectMapper = Jackson2Mappers.PLAIN

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    fun `현재 동작 - PATCH로 빈 제목과 공백만 있는 내용을 보내면 200이고 응답과 DB에 받은 값 그대로 저장된다`() {
        val author = createAndSaveMember()
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "원래 제목", content = "원래 내용", member = author, board = createAndSaveBoard())
        )

        multipart(author, mapOf("title" to BLANK_TITLE, "content" to BLANK_CONTENT))
            .patch(FEED_PATH, feed.id)
            .then()
            .statusCode(200)
            .body("data.title", equalTo(BLANK_TITLE))
            .body("data.content", equalTo(BLANK_CONTENT))

        assertThat(storedTitleAndContent(feed.id!!)).containsExactly(BLANK_TITLE, BLANK_CONTENT)
    }

    @Test
    fun `현재 동작 - POST로 같은 빈 제목과 공백만 있는 내용을 보내면 400 C101이고 피드 행이 생기지 않는다`() {
        val author = createAndSaveMember()
        val request = mapOf("title" to BLANK_TITLE, "content" to BLANK_CONTENT, "boardId" to createAndSaveBoard().id)

        multipart(author, request)
            .post(FEEDS_PATH)
            .then()
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))

        assertThat(jdbcTemplate.queryForObject(COUNT_FEEDS, Int::class.java)).isZero()
    }

    private fun multipart(author: MemberJpaEntity, request: Map<String, Any?>): RequestSpecification =
        RestAssured.given()
            .headers(createAuthHeaders(author.id))
            .contentType(ContentType.MULTIPART)
            .multiPart(
                MultiPartSpecBuilder(objectMapper.writeValueAsString(request))
                    .controlName("request")
                    .mimeType("application/json")
                    .charset(Charsets.UTF_8)
                    .build()
            )

    private fun storedTitleAndContent(feedId: Long): List<Any?> {
        val row = jdbcTemplate.queryForMap(SELECT_TITLE_CONTENT, feedId)
        return listOf(row["title"], row["content"])
    }

    private companion object {
        const val FEEDS_PATH = "/api/v1/feeds"
        const val FEED_PATH = "/api/v1/feeds/{feedId}"
        const val BLANK_TITLE = ""
        const val BLANK_CONTENT = "   "
        const val COUNT_FEEDS = "SELECT COUNT(*) FROM feed"
        const val SELECT_TITLE_CONTENT = "SELECT title, content FROM feed WHERE id = ?"
    }
}
