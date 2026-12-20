package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.response.Response
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

@DisplayName(
    "어드민 게시판 단건 조회 화면의 id 경계 - 게시판 수정·글 작성 화면은 0·음수·없는 id 모두 " +
        "게시판 조회에서 404 BO001 JSON이다 (READ-04 기준)"
)
class AdminBoardLookupIdBoundaryControllerTest : BaseControllerTest() {

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @ParameterizedTest(name = "{0} boardId={1}")
    @MethodSource("pagesAndIds")
    fun `0 이하·없는 boardId는 404 BO001이다`(path: String, boardId: Long) {
        ErrorResponseBytes.assertExact(page(path, boardId), BoardErrorCode.BOARD_NOT_FOUND)
    }

    private fun page(path: String, boardId: Long): Response =
        RestAssured.given()
            .sessionId(adminSessionId)
            .urlEncodingEnabled(false)
            .`when`()
            .get(path.replace(BOARD_ID, boardId.toString()))

    companion object {
        private const val BOARD_ID = "{boardId}"
        private val PAGES = listOf("/admin/board/$BOARD_ID/edit", "/admin/board/$BOARD_ID/feeds/new")
        private val IDS = listOf(0L, -1L, 999_999L)

        @JvmStatic
        fun pagesAndIds(): List<Arguments> = PAGES.flatMap { path -> IDS.map { Arguments.of(path, it) } }
    }
}
