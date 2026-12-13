package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.dto.board.BoardOrderRequest
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.application.usecase.ReorderBoardsUseCaseImpl
import com.example.mykku.board.exception.BoardOrderMismatchException
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("어드민 게시판 순서 저장 API 통합 테스트")
class AdminBoardOrderApiControllerTest : BaseControllerTest() {

    private lateinit var adminSessionId: String
    private lateinit var first: BoardJpaEntity
    private lateinit var second: BoardJpaEntity
    private lateinit var third: BoardJpaEntity

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        first = createAndSaveBoard(title = "첫째")
        second = createAndSaveBoard(title = "둘째")
        third = createAndSaveBoard(title = "셋째")
    }

    @Test
    @DisplayName("지금 있는 게시판 ID를 모두 한 번씩 보내면 200이고, 응답·앱 게시판 목록·어드민 목록이 모두 보낸 순서다")
    fun `순서 저장 - 보낸 순서가 앱과 어드민 목록 순서가 된다`() {
        val requested = listOf(third.id!!, first.id!!, second.id!!)

        reorder("""{"boardIds":[${requested.joinToString(",")}]}""")
            .statusCode(200)
            .body("message", equalTo("게시판 순서가 저장되었습니다"))
            .body("data.boards.id", contains(*requested.map { it.toInt() }.toTypedArray()))

        assertThat(appBoardIds()).containsExactlyElementsOf(requested)
        assertThat(adminBoardIds()).containsExactlyElementsOf(requested)
    }

    @Test
    @DisplayName("저장한 순서 뒤에 새로 만든 게시판은 맨 뒤에 붙는다")
    fun `순서 저장 뒤 새 게시판은 맨 뒤다`() {
        reorder("""{"boardIds":[${third.id},${second.id},${first.id}]}""").statusCode(200)

        val created = createBoardThroughAdmin("넷째")

        assertThat(appBoardIds()).containsExactly(third.id, second.id, first.id, created)
    }

    @Test
    @DisplayName("ID가 빠지거나, 겹치거나, 없는 게시판 ID가 섞이면 400 C101이고 순서는 그대로다")
    fun `순서 저장 - 빠짐·중복·없는 ID는 400 C101`() {
        listOf(
            "[${third.id},${first.id}]",
            "[${third.id},${first.id},${first.id},${second.id}]",
            "[${third.id},${first.id},${second.id},999999]"
        ).forEach { ids ->
            reorder("""{"boardIds":$ids}""")
                .statusCode(400)
                .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
                .body("message", equalTo(BoardOrderMismatchException.MESSAGE))
        }

        assertThat(appBoardIds()).containsExactly(first.id, second.id, third.id)
    }

    @Test
    @DisplayName("boardIds가 없거나 null 원소가 있으면 400 C101에 검증 메시지가 오고 순서는 그대로다")
    fun `순서 저장 - boardIds 없음과 null 원소는 400 C101`() {
        reorder("{}").statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
            .body("message", equalTo(BoardOrderRequest.BOARD_IDS_REQUIRED_MESSAGE))
        reorder("""{"boardIds":[${third.id},null,${first.id},${second.id}]}""").statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
            .body("message", equalTo(BoardOrderRequest.BOARD_IDS_NULL_MESSAGE))

        assertThat(appBoardIds()).containsExactly(first.id, second.id, third.id)
    }

    @Test
    @DisplayName("저장에 성공하면 커밋 뒤 INFO 로그에 보낸 순서를 남기고, 400으로 막힌 요청은 로그를 남기지 않는다")
    fun `순서 저장 - 성공만 INFO 로그를 남긴다`() {
        val requested = listOf(third.id!!, first.id!!, second.id!!)

        val messages = LogCapture(ReorderBoardsUseCaseImpl::class.java).use { logs ->
            reorder("""{"boardIds":[${third.id},${first.id}]}""").statusCode(400)
            reorder("""{"boardIds":[${requested.joinToString(",")}]}""").statusCode(200)
            logs.messages(Level.INFO)
        }

        assertThat(messages).containsExactly("admin reorder boards boardIds=$requested")
    }

    @Test
    @DisplayName("관리자 세션이 없으면 401 AD202이고 순서는 그대로다")
    fun `순서 저장 - 세션 없으면 401`() {
        RestAssured.given()
            .contentType(ContentType.JSON)
            .body("""{"boardIds":[${third.id},${second.id},${first.id}]}""")
            .`when`()
            .put(ORDER_PATH)
            .then()
            .statusCode(401)
            .body("code", equalTo(AdminErrorCode.UNAUTHORIZED.code))

        assertThat(appBoardIds()).containsExactly(first.id, second.id, third.id)
    }

    private fun reorder(body: String): ValidatableResponse = RestAssured.given()
        .sessionId(adminSessionId)
        .contentType(ContentType.JSON)
        .body(body)
        .`when`()
        .put(ORDER_PATH)
        .then()

    private fun createBoardThroughAdmin(title: String): Long = RestAssured.given()
        .sessionId(adminSessionId)
        .contentType("multipart/form-data")
        .multiPart(MultiPartSpecBuilder(title).controlName("title").charset(Charsets.UTF_8).build())
        .multiPart("logo", "logo.png", "fake-image".toByteArray(), "image/png")
        .`when`()
        .post("/admin/api/v1/boards")
        .then()
        .statusCode(200)
        .extract().jsonPath().getLong("data.id")

    private fun appBoardIds(): List<Long> = RestAssured.given()
        .`when`()
        .get("/api/v1/boards")
        .then()
        .statusCode(200)
        .extract().jsonPath().getList<Int>("data.boards.id").map { it.toLong() }

    private fun adminBoardIds(): List<Long> {
        val html = RestAssured.given().sessionId(adminSessionId)
            .`when`().get("/admin/board")
            .then().statusCode(200)
            .extract().asString()
        return BOARD_ROW_ID.findAll(html).map { it.groupValues[1].toLong() }.distinct().toList()
    }

    private companion object {
        const val ORDER_PATH = "/admin/api/v1/boards/order"
        val BOARD_ROW_ID = Regex("data-board-id=\"(\\d+)\"")
    }
}
