package com.example.mykku.board.adapter.input.web

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import org.hamcrest.Matchers.contains
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("게시판 목록의 표시 순서(display_order) 통합 테스트")
class BoardDisplayOrderControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("게시판 목록 조회 - id·제목 순서와 다른 표시 순서를 따르고, 표시 순서가 같으면 id 오름차순이다 (응답 모양은 그대로)")
    fun `getBoards - 표시 순서 오름차순, 같으면 id 오름차순`() {
        ORDERED_BOARDS.forEach { (id, displayOrder) -> insertBoard(id, displayOrder) }

        RestAssured.given()
            .`when`()
            .get("/api/v1/boards")
            .then()
            .statusCode(200)
            .body("data.boards.id", contains(23, 37, 42, 11))
            .body("data.boards.title", contains("게시판23", "게시판37", "게시판42", "게시판11"))
            .body("data.boards[0].keySet()", contains("id", "title", "logo"))
    }

    private fun insertBoard(id: Long, displayOrder: Int) {
        jdbcTemplate.update(INSERT_BOARD, id, "게시판$id", "https://cdn.example.com/board/$id.png", displayOrder, AT, AT)
    }

    private companion object {
        const val INSERT_BOARD =
            "INSERT INTO board (id, title, logo, display_order, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)"
        val AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        val ORDERED_BOARDS = listOf(11L to 3, 42L to 2, 23L to 1, 37L to 2)
    }
}
