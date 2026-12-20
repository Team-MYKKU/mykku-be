package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.dto.board.PinFeedRequest
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.admin.exception.AdminExceptionHandler
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.application.dto.GetAdminBoardFeedQuery
import com.example.mykku.feed.application.dto.PinBoardFeedCommand
import com.example.mykku.feed.application.dto.ListAdminBoardFeedsQuery
import com.example.mykku.feed.application.port.input.GetAdminBoardFeedUseCase
import com.example.mykku.feed.application.port.input.ListAdminBoardFeedsUseCase
import com.example.mykku.feed.application.port.input.PinBoardFeedUseCase
import com.example.mykku.feed.application.usecase.PinBoardFeedUseCaseImpl
import com.example.mykku.feed.domain.vo.BoardFeedFilter
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.feed.exception.FeedsNotInBoardException
import com.example.mykku.feed.exception.PinnedFeedChangedException
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate

@DisplayName("어드민 게시판 고정 글 지정·해제 API 통합 테스트")
class AdminBoardPinnedFeedApiControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var listAdminBoardFeedsUseCase: ListAdminBoardFeedsUseCase

    @Autowired
    private lateinit var getAdminBoardFeedUseCase: GetAdminBoardFeedUseCase

    @Autowired
    private lateinit var pinBoardFeedUseCase: PinBoardFeedUseCase

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String
    private lateinit var board: BoardJpaEntity
    private lateinit var otherBoard: BoardJpaEntity
    private lateinit var first: FeedJpaEntity
    private lateinit var second: FeedJpaEntity

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        otherBoard = createAndSaveBoard(title = "다른 게시판")
        board = createAndSaveBoard(title = "공지 게시판")
        first = saveFeed(board, "첫 공지")
        second = saveFeed(board, "둘째 공지")
    }

    @Test
    @DisplayName("지정 - 그 게시판의 글을 고정하면 200이고, 다른 글을 고정하면 앞 고정을 바꾼다(게시판당 1개)")
    fun `지정과 교체`() {
        pin(board.id!!, first.id!!).statusCode(200)
            .body("message", equalTo("고정 글이 지정되었습니다"))
            .body("data.boardId", equalTo(board.id!!.toInt()))
            .body("data.feedId", equalTo(first.id!!.toInt()))
        assertThat(pinnedFeedIdOf(board)).isEqualTo(first.id)

        pin(board.id!!, second.id!!).statusCode(200)

        assertThat(pinnedFeedIdOf(board)).isEqualTo(second.id)
        appPinned(board.id!!).body("data.feeds.id", contains(second.id!!.toInt()))
    }

    @Test
    @DisplayName("지정 - 다른 게시판의 글이면 400 C101에 고정용 메시지와 그 글 ID가 오고 앞 고정은 그대로다")
    fun `다른 게시판의 글은 400`() {
        pin(board.id!!, first.id!!).statusCode(200)
        val elsewhere = saveFeed(otherBoard, "남의 글")

        pin(board.id!!, elsewhere.id!!).statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
            .body("message", equalTo(FeedsNotInBoardException.PIN_MESSAGE))
            .body("invalidFeedIds", contains(elsewhere.id!!.toInt()))

        assertThat(pinnedFeedIdOf(board)).isEqualTo(first.id)
    }

    @Test
    @DisplayName("지정 - 없는 글은 404 FD001, 없는 게시판은 404 BO001, feedId가 없으면 400 C101이다")
    fun `없는 글·게시판과 feedId 누락`() {
        pin(board.id!!, 999999L).statusCode(404).body("code", equalTo(FeedErrorCode.FEED_NOT_FOUND.code))
        pin(999999L, first.id!!).statusCode(404).body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))
        request("{}").put(path(board.id!!)).then().statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
            .body("message", equalTo(PinFeedRequest.FEED_ID_REQUIRED_MESSAGE))

        assertThat(pinnedFeedIdOf(board)).isNull()
    }

    @Test
    @DisplayName("지정 - 화면이 본 고정 글(expectedPinnedFeedId)이 지금 고정 글과 같으면 바꾸고, 다르면 409 C301이며 고정은 그대로다")
    fun `지정 - 화면이 본 고정 글이 다르면 409`() {
        pin(board.id!!, first.id!!).statusCode(200)

        pinExpecting(board.id!!, second.id!!, expected = "${second.id}").statusCode(409)
            .body("code", equalTo(CommonErrorCode.RESOURCE_LOCK_CONFLICT.code))
            .body("message", equalTo(PinnedFeedChangedException.MESSAGE))
        assertThat(pinnedFeedIdOf(board)).isEqualTo(first.id)

        pinExpecting(board.id!!, second.id!!, expected = "${first.id}").statusCode(200)
        assertThat(pinnedFeedIdOf(board)).isEqualTo(second.id)
    }

    @Test
    @DisplayName("지정 - expectedPinnedFeedId를 null로 보내면 '고정 없음'이어야 바꾸고, 고정이 있으면 409다(필드를 빼면 조건 없음)")
    fun `지정 - expectedPinnedFeedId null은 고정 없음 조건이다`() {
        pinExpecting(board.id!!, first.id!!, expected = "null").statusCode(200)
        assertThat(pinnedFeedIdOf(board)).isEqualTo(first.id)

        pinExpecting(board.id!!, second.id!!, expected = "null").statusCode(409)
            .body("code", equalTo(CommonErrorCode.RESOURCE_LOCK_CONFLICT.code))
        assertThat(pinnedFeedIdOf(board)).isEqualTo(first.id)

        pin(board.id!!, second.id!!).statusCode(200)
        assertThat(pinnedFeedIdOf(board)).isEqualTo(second.id)
    }

    @Test
    @DisplayName("해제 - expectedFeedId가 지금 고정 글이면 풀고, 다르면 409 C301이며 고정은 그대로다(파라미터가 없으면 조건 없음)")
    fun `해제 - 화면이 본 고정 글이 다르면 409`() {
        pin(board.id!!, second.id!!).statusCode(200)

        unpinExpecting(board.id!!, first.id!!).statusCode(409)
            .body("code", equalTo(CommonErrorCode.RESOURCE_LOCK_CONFLICT.code))
            .body("message", equalTo(PinnedFeedChangedException.MESSAGE))
        assertThat(pinnedFeedIdOf(board)).isEqualTo(second.id)

        unpinExpecting(board.id!!, second.id!!).statusCode(200)
        assertThat(pinnedFeedIdOf(board)).isNull()
        unpinExpecting(board.id!!, second.id!!).statusCode(409)
    }

    @Test
    @DisplayName("조건은 화면이 보는 고정 글과 같게, 다른 게시판의 글을 가리키는 어긋난 고정을 '고정 없음'으로 보고 검사한다")
    fun `조건 검사는 어긋난 고정을 고정 없음으로 본다`() {
        val elsewhere = saveFeed(otherBoard, "남의 글")
        jdbcTemplate.update("UPDATE board SET pinned_feed_id = ? WHERE id = ?", elsewhere.id, board.id)

        val warnings = LogCapture(AdminExceptionHandler::class.java).use { logs ->
            unpinExpecting(board.id!!, elsewhere.id!!).statusCode(409)
                .body("code", equalTo(CommonErrorCode.RESOURCE_LOCK_CONFLICT.code))
            logs.messages(Level.WARN)
        }
        assertThat(warnings.single()).endsWith(
            "boardId=${board.id}, expected=Exactly(feedId=${elsewhere.id}), shown=null, stored=${elsewhere.id}"
        )
        assertThat(pinnedFeedIdOf(board)).isEqualTo(elsewhere.id)

        pinExpecting(board.id!!, first.id!!, expected = "null").statusCode(200)
        assertThat(pinnedFeedIdOf(board)).isEqualTo(first.id)
    }

    @Test
    @DisplayName("검사 순서는 게시판 → 조건 → 글 → 다른 게시판 글이다(조건이 다르면 없는 글·다른 게시판 글이어도 409)")
    fun `검사 순서`() {
        pin(board.id!!, first.id!!).statusCode(200)
        val elsewhere = saveFeed(otherBoard, "남의 글")

        pinExpecting(999999L, 999999L, expected = "${first.id}").statusCode(404)
            .body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))
        pinExpecting(board.id!!, 999999L, expected = "${second.id}").statusCode(409)
            .body("code", equalTo(CommonErrorCode.RESOURCE_LOCK_CONFLICT.code))
        pinExpecting(board.id!!, elsewhere.id!!, expected = "null").statusCode(409)
        pinExpecting(board.id!!, 999999L, expected = "${first.id}").statusCode(404)
            .body("code", equalTo(FeedErrorCode.FEED_NOT_FOUND.code))
        pinExpecting(board.id!!, elsewhere.id!!, expected = "${first.id}").statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
        assertThat(pinnedFeedIdOf(board)).isEqualTo(first.id)
    }

    @Test
    @DisplayName("해제 - 200 data null로 고정을 지우고, 고정이 없어도 200이며, 없는 게시판은 404 BO001이다")
    fun `해제`() {
        pin(board.id!!, first.id!!).statusCode(200)

        unpin(board.id!!).statusCode(200).body("message", equalTo("고정 글이 해제되었습니다")).body("data", nullValue())
        assertThat(pinnedFeedIdOf(board)).isNull()

        unpin(board.id!!).statusCode(200)
        unpin(999999L).statusCode(404).body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))
    }

    @Test
    @DisplayName("지정·교체·해제는 커밋 뒤 INFO 로그에 게시판 ID·글 ID·앞 고정 글 ID를 남기고, 되돌린 지정은 로그를 남기지 않는다")
    fun `지정·해제 로그는 커밋 뒤에만 남긴다`() {
        val messages = LogCapture(PinBoardFeedUseCaseImpl::class.java).use { logs ->
            TransactionTemplate(transactionManager).executeWithoutResult { status ->
                pinBoardFeedUseCase.pin(PinBoardFeedCommand(board.id!!, second.id!!))
                status.setRollbackOnly()
            }
            pin(board.id!!, first.id!!).statusCode(200)
            pin(board.id!!, second.id!!).statusCode(200)
            unpin(board.id!!).statusCode(200)
            logs.messages(Level.INFO)
        }

        assertThat(messages).containsExactly(
            "admin pin feed boardId=${board.id}, feedId=${first.id}, previousFeedId=null",
            "admin pin feed boardId=${board.id}, feedId=${second.id}, previousFeedId=${first.id}",
            "admin unpin feed boardId=${board.id}, previousFeedId=${second.id}"
        )
    }

    @Test
    @DisplayName("관리자 세션이 없으면 지정·해제 모두 401 AD202이고 고정은 그대로다")
    fun `세션 없으면 401`() {
        RestAssured.given().contentType(ContentType.JSON).body("""{"feedId":${first.id}}""")
            .`when`().put(path(board.id!!))
            .then().statusCode(401).body("code", equalTo(AdminErrorCode.UNAUTHORIZED.code))
        RestAssured.given().`when`().delete(path(board.id!!))
            .then().statusCode(401).body("code", equalTo(AdminErrorCode.UNAUTHORIZED.code))

        assertThat(pinnedFeedIdOf(board)).isNull()
    }

    @Test
    @DisplayName("어드민 글 목록·상세 모델은 그 게시판의 고정 글(ID·제목)을 주고, 상세는 그 글이 고정 글인지도 준다")
    fun `어드민 목록·상세 모델의 고정 글`() {
        pin(board.id!!, second.id!!).statusCode(200)

        val page = listAdminBoardFeedsUseCase.execute(listQuery(board))
        val pinnedDetail = getAdminBoardFeedUseCase.execute(GetAdminBoardFeedQuery(board.id!!, second.id!!))
        val otherDetail = getAdminBoardFeedUseCase.execute(GetAdminBoardFeedQuery(board.id!!, first.id!!))

        assertThat(page.pinnedFeed?.let { it.id to it.title }).isEqualTo(second.id to "둘째 공지")
        assertThat(pinnedDetail.pinned).isTrue()
        assertThat(otherDetail.pinned).isFalse()
        assertThat(otherDetail.boardPinnedFeed?.title).isEqualTo("둘째 공지")
    }

    @Test
    @DisplayName("어드민 글 목록·상세 모델은 고정 글 ID가 다른 게시판의 글을 가리키면(어긋난 데이터) 고정 글이 없는 것으로 본다")
    fun `어드민 모델은 어긋난 고정을 무시한다`() {
        val elsewhere = saveFeed(otherBoard, "남의 글")
        jdbcTemplate.update("UPDATE board SET pinned_feed_id = ? WHERE id = ?", elsewhere.id, board.id)

        assertThat(listAdminBoardFeedsUseCase.execute(listQuery(board)).pinnedFeed).isNull()
        assertThat(getAdminBoardFeedUseCase.execute(GetAdminBoardFeedQuery(board.id!!, first.id!!)).boardPinnedFeed)
            .isNull()
    }

    private fun listQuery(target: BoardJpaEntity) =
        ListAdminBoardFeedsQuery(target.id!!, BoardFeedFilter.of(null, null), PageRequest.of(0, 20))

    private fun pin(boardId: Long, feedId: Long): ValidatableResponse =
        request("""{"feedId":$feedId}""").put(path(boardId)).then()

    private fun unpin(boardId: Long): ValidatableResponse =
        RestAssured.given().sessionId(adminSessionId).`when`().delete(path(boardId)).then()

    private fun pinExpecting(boardId: Long, feedId: Long, expected: String): ValidatableResponse =
        request("""{"feedId":$feedId,"expectedPinnedFeedId":$expected}""").put(path(boardId)).then()

    private fun unpinExpecting(boardId: Long, expectedFeedId: Long): ValidatableResponse =
        RestAssured.given().sessionId(adminSessionId).queryParam("expectedFeedId", expectedFeedId)
            .`when`().delete(path(boardId)).then()

    private fun request(body: String) =
        RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON).body(body).`when`()

    private fun appPinned(boardId: Long): ValidatableResponse =
        RestAssured.given().`when`().get("/api/v1/boards/$boardId/feeds/pinned").then().statusCode(200)

    private fun path(boardId: Long): String = "/admin/api/v1/boards/$boardId/pinned-feed"

    private fun saveFeed(target: BoardJpaEntity, title: String): FeedJpaEntity =
        feedJpaRepository.save(FeedJpaEntity(title = title, content = "본문", board = target))

    private fun pinnedFeedIdOf(target: BoardJpaEntity): Long? = jdbcTemplate.queryForObject(
        "SELECT pinned_feed_id FROM board WHERE id = ?",
        Long::class.javaObjectType,
        target.id
    )
}
