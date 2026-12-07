package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.util.MultipartParts
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("현재 동작 - 피드 작성 request 파트에서 boardId를 빼거나 null로 보내면 0으로 읽혀 404 BO001이다 (BUG-52)")
class FeedCreateBoardIdMissingCurrentBehaviorControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @ParameterizedTest(name = "{0}")
    @ValueSource(
        strings = [
            """{"title":"게시판 없는 피드","content":"본문"}""",
            """{"title":"게시판 없는 피드","content":"본문","boardId":null}"""
        ]
    )
    fun `현재 동작 - boardId를 빼거나 null로 보내면 404 BO001이고 이미지를 올리지 않으며 피드 행이 생기지 않는다`(json: String) {
        createAndSaveBoard()
        val author = createAndSaveMember()

        postFeed(author.id, json).then()
            .statusCode(404)
            .body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))
            .body("message", equalTo(BoardErrorCode.BOARD_NOT_FOUND.message))

        assertThat(testImageUploadService.uploadedUrls).isEmpty()
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM feed", Int::class.java)).isZero()
    }

    private fun postFeed(memberPk: Long, json: String): Response =
        RestAssured.given()
            .headers(createAuthHeaders(memberPk))
            .contentType(ContentType.MULTIPART)
            .multiPart(
                MultiPartSpecBuilder(json).controlName("request").mimeType("application/json")
                    .charset(Charsets.UTF_8).build()
            )
            .multiPart(MultipartParts.image("images"))
            .post("/api/v1/feeds")
}
