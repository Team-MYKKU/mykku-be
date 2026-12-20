package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName(
    "어드민 게시판 삭제의 feedAction·targetBoardId 바인딩 - 대소문자를 가리고 형식이 틀리면 게시판 조회 전에 400 C106, " +
        "빈 feedAction은 처리 방식 없음, 앞뒤 공백은 잘라 받는다 (READ-04 기준)"
)
class AdminBoardDeleteFeedActionBindingControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String
    private lateinit var board: BoardJpaEntity
    private lateinit var target: BoardJpaEntity
    private lateinit var feed: FeedJpaEntity

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        board = createAndSaveBoard(title = "지울 게시판")
        target = createAndSaveBoard(title = "대상 게시판")
        feed = feedJpaRepository.save(FeedJpaEntity(title = "글", content = "내용", board = board))
    }

    @Test
    @DisplayName("소문자 feedAction=move는 MOVE로 받지 않아 400 C106이고 게시판과 글은 그대로다")
    fun `소문자 move는 C106이다`() {
        val response = deleteBoard(board.id!!, "?feedAction=move&targetBoardId=${target.id}")

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_PARAMETER_TYPE)
        assertBoardAndFeedKept()
    }

    @Test
    @DisplayName("targetBoardId=abc는 400 C106이고 게시판과 글은 그대로다")
    fun `숫자가 아닌 targetBoardId는 C106이다`() {
        val response = deleteBoard(board.id!!, "?feedAction=MOVE&targetBoardId=abc")

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_PARAMETER_TYPE)
        assertBoardAndFeedKept()
    }

    @Test
    @DisplayName("없는 게시판에 모르는 feedAction ARCHIVE를 보내면 404 BO001보다 먼저 400 C106이다")
    fun `없는 게시판과 모르는 feedAction은 C106이다`() {
        val response = deleteBoard(MISSING_BOARD_ID, "?feedAction=ARCHIVE")

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_PARAMETER_TYPE)
    }

    @Test
    @DisplayName("글이 있는 게시판에 빈 feedAction을 보내면 처리 방식이 없는 것으로 보아 409 BO301이고 게시판과 글은 그대로다")
    fun `빈 feedAction은 BO301이다`() {
        val response = deleteBoard(board.id!!, "?feedAction=")

        ErrorResponseBytes.assertExact(response, BoardErrorCode.BOARD_HAS_FEEDS)
        assertBoardAndFeedKept()
    }

    @Test
    @DisplayName("feedAction=%20MOVE%20은 앞뒤 공백을 잘라 MOVE로 받아 글을 대상 게시판으로 옮기고 게시판을 지운다")
    fun `앞뒤 공백이 붙은 MOVE는 200이다`() {
        val response = deleteBoard(board.id!!, "?feedAction=%20MOVE%20&targetBoardId=${target.id}")

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.contentType).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(DELETED_BODY)
        assertThat(boardJpaRepository.existsById(board.id!!)).isFalse()
        assertThat(boardIdOf(feed.id!!)).isEqualTo(target.id)
    }

    private fun assertBoardAndFeedKept() {
        assertThat(boardJpaRepository.existsById(board.id!!)).isTrue()
        assertThat(boardIdOf(feed.id!!)).isEqualTo(board.id)
    }

    private fun deleteBoard(boardId: Long, query: String): Response =
        RestAssured.given()
            .sessionId(adminSessionId)
            .urlEncodingEnabled(false)
            .`when`()
            .delete("/admin/api/v1/boards/$boardId$query")

    private fun boardIdOf(feedId: Long): Long? =
        jdbcTemplate.queryForObject("SELECT board_id FROM feed WHERE id = ?", Long::class.java, feedId)

    private companion object {
        const val MISSING_BOARD_ID = 999_999L
        const val DELETED_BODY = """{"message":"게시판이 삭제되었습니다","data":null}"""
    }
}
