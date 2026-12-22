package com.example.mykku.board.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("게시판 공개 상태 노출 통합 테스트 - 비공개·테스터만 게시판은 일반 회원·비로그인에게 없는 게시판과 같다(B1~B9)")
class BoardVisibilityLeakControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var general: MemberJpaEntity
    private lateinit var tester: MemberJpaEntity
    private lateinit var boards: Map<String, Long>

    @BeforeEach
    fun seed() {
        (1..3).forEach { createAndSaveMember(memberId = "spacer$it", email = "sp$it@example.com", socialId = "sp$it") }
        general = createAndSaveMember(memberId = "general01", email = "general@example.com", socialId = "general")
        tester = createAndSaveMember(memberId = "tester01", email = "tester@example.com", socialId = "tester")
        markTester(tester.id)
        boards = BOARD_ROWS.associate { (name, visibility, order) -> name to saveBoard(name, visibility, order) }
    }

    @Nested
    @DisplayName("B1 게시판 목록")
    inner class BoardList {

        @Test
        @DisplayName("비로그인·일반 회원은 공개 게시판만 표시 순서대로 받고 비공개·테스터만은 받지 않는다")
        fun `공개 게시판만`() {
            val expected = listOf("공개2", "공개1").map { boards.getValue(it) }

            assertThat(listIds(RestAssured.given().get(LIST))).containsExactlyElementsOf(expected)
            assertThat(listIds(asMember(general).get(LIST))).containsExactlyElementsOf(expected)
        }

        @Test
        @DisplayName("숨긴 게시판을 만들기 전후로 일반 회원의 목록 응답 본문이 같다")
        fun `숨긴 게시판 전후 공개 응답`() {
            jdbcTemplate.update("DELETE FROM board WHERE visibility <> 'PUBLIC'")
            val before = body(asMember(general).get(LIST))

            saveBoard("새 테스터만", TESTER_ONLY, 0)
            saveBoard("새 비공개", PRIVATE, 0)

            assertThat(body(asMember(general).get(LIST))).isEqualTo(before)
        }
    }

    private fun saveBoard(title: String, visibility: String, order: Int): Long {
        val id = createAndSaveBoard(title = title).id!!
        jdbcTemplate.update("UPDATE board SET visibility = ?, display_order = ? WHERE id = ?", visibility, order, id)
        return id
    }

    private fun listIds(response: Response): List<Long> {
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response.jsonPath().getList("data.boards.id", Long::class.java)
    }

    private fun body(response: Response): String = String(response.asByteArray(), Charsets.UTF_8)

    private fun asMember(member: MemberJpaEntity) = RestAssured.given().headers(createAuthHeaders(member.id))

    private companion object {
        const val PRIVATE = "PRIVATE"
        const val TESTER_ONLY = "TESTER_ONLY"
        const val PUBLIC = "PUBLIC"
        const val LIST = "/api/v1/boards"
        val BOARD_ROWS = listOf(
            Triple("공개1", PUBLIC, 3), Triple("테스터만", TESTER_ONLY, 1), Triple("비공개", PRIVATE, 2),
            Triple("공개2", PUBLIC, 1)
        )
    }
}
