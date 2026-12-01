package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("어드민 게시판 목록 화면의 게시판 순서 통합 테스트")
class AdminBoardListOrderViewControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("게시판 목록 화면 - 저장 순서·제목 순서와 다른 id를 가진 게시판 4개는 앱 게시판 목록과 같은 id 오름차순으로 나온다")
    fun `list - 게시판 행은 앱 게시판 목록과 같은 id 오름차순이다`() {
        UNORDERED_BOARDS.forEach { (id, title) -> insertBoard(id, title) }

        val adminBoardIds = BOARD_ROW_ID.findAll(adminBoardListHtml()).map { it.groupValues[1].toLong() }.toList()

        assertThat(adminBoardIds).containsExactly(11L, 23L, 37L, 42L)
        assertThat(adminBoardIds).isEqualTo(appBoardIds())
    }

    private fun adminBoardListHtml(): String = RestAssured.given()
        .sessionId(getAdminSessionId())
        .`when`()
        .get("/admin/board")
        .then()
        .statusCode(200)
        .extract().asString()

    private fun appBoardIds(): List<Long> = RestAssured.given()
        .`when`()
        .get("/api/v1/boards")
        .then()
        .statusCode(200)
        .extract().jsonPath().getList<Int>("data.boards.id").map { it.toLong() }

    private fun insertBoard(id: Long, title: String) {
        jdbcTemplate.update(INSERT_BOARD, id, title, "https://cdn.example.com/board/$id.png", CREATED_AT, CREATED_AT)
    }

    private companion object {
        const val INSERT_BOARD = "INSERT INTO board (id, title, logo, created_at, updated_at) VALUES (?, ?, ?, ?, ?)"
        val BOARD_ROW_ID = Regex("data-board-id=\"(\\d+)\"")
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        val UNORDERED_BOARDS = listOf(37L to "다 게시판", 11L to "라 게시판", 42L to "나 게시판", 23L to "가 게시판")
    }
}
