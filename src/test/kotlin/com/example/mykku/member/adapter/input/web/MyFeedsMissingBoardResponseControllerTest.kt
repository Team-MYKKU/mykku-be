package com.example.mykku.member.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.util.ByteGolden
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.UncheckedRowDelete
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("내 피드 목록 응답 현재 동작 - 게시판 행이 없는 피드는 board가 빈 문자열이다 (READ-25 기준, FK 검사를 끄고 지운 픽스처)")
class MyFeedsMissingBoardResponseControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val rows by lazy { FeedFixtureRows(jdbcTemplate) }

    @Test
    @DisplayName("게시판 행이 없는 피드는 board가 빈 문자열이고 다른 피드는 그대로이며 응답 바이트는 기준 골든과 같다")
    fun `내 피드 목록 - 게시판 없음`() {
        val owner = createAndSaveMember("feedowner", "작성자", "owner@example.com", "owner", profileImage = PROFILE)
        val missingBoard = createAndSaveBoard(title = "사라진 게시판").id!!
        feed(createAndSaveBoard(title = "남은 게시판").id!!, owner.id, "남은 게시판 글", "2026-11-01 10:00:00.123456")
        feed(missingBoard, owner.id, "사라진 게시판 글", "2026-11-02 10:00:00.654321")
        assertThat(UncheckedRowDelete(jdbcTemplate).delete("board", missingBoard)).isEqualTo(1)

        val bytes = RestAssured.given().headers(createAuthHeaders(owner.id)).`when`().get("/api/v1/members/me/feeds")
            .then().statusCode(200).extract().asByteArray()

        ByteGolden.assertSame("p41a/my-feeds-missing-board.json", String(bytes, UTF_8))
    }

    private fun feed(boardId: Long, memberPk: Long, title: String, createdAt: String) {
        val id = rows.feed(boardId, memberPk)
        rows.execute(UPDATE_FEED, title, "$title 본문", createdAt, createdAt, id)
        rows.tag(id, "$title 태그")
    }

    private companion object {
        const val PROFILE = "https://cdn.example.com/profile/owner.png"
        const val UPDATE_FEED = "UPDATE feed SET title = ?, content = ?, created_at = ?, updated_at = ? WHERE id = ?"
    }
}
