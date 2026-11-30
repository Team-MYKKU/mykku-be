package com.example.mykku.board.adapter.input.web

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import org.hamcrest.Matchers.contains
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("게시판 목록의 id 오름차순(생성순) 통합 테스트")
class BoardListOrderControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("게시판 목록 조회 - 저장 순서·제목 순서와 다른 id를 가진 게시판 4개는 id 오름차순으로 나온다")
    fun `getBoards - 저장 순서나 제목 순서가 아니라 id 오름차순이다`() {
        UNORDERED_BOARDS.forEach { (id, title) -> insertBoard(id, title) }

        RestAssured.given()
            .`when`()
            .get("/api/v1/boards")
            .then()
            .statusCode(200)
            .body("data.boards.id", contains(11, 23, 37, 42))
            .body("data.boards.title", contains("라 게시판", "가 게시판", "다 게시판", "나 게시판"))
    }

    private fun insertBoard(id: Long, title: String) {
        jdbcTemplate.update(INSERT_BOARD, id, title, "https://cdn.example.com/board/$id.png", CREATED_AT, CREATED_AT)
    }

    private companion object {
        const val INSERT_BOARD = "INSERT INTO board (id, title, logo, created_at, updated_at) VALUES (?, ?, ?, ?, ?)"
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        val UNORDERED_BOARDS = listOf(37L to "다 게시판", 11L to "라 게시판", 42L to "나 게시판", 23L to "가 게시판")
    }
}
