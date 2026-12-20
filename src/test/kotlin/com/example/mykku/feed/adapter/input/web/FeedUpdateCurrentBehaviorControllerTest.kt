package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("피드 수정 현재 동작 고정 - request 파트 boardId 무시·형식 오류와 응답 updatedAt (MAINT-42·TEST-065·BUG-50)")
class FeedUpdateCurrentBehaviorControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @ParameterizedTest(name = "{displayName} [{0}]")
    @MethodSource("ignoredBoardIds")
    @DisplayName(
        "현재 동작: boardId가 다른 게시판·없는 게시판·0·음수·Long 최댓값·생략·null·숫자 문자열·빈 문자열이어도 200이고 " +
            "응답 바이트가 같으며 저장된 게시판이 그대로다"
    )
    fun `현재 동작 - boardId는 값과 관계없이 저장과 응답에 반영되지 않는다`(case: String, boardIdJson: String?) {
        val fixture = saveFixture(pinTimes = true)

        val response = patch(fixture, requestJson(boardIdJson))

        assertResponse(response, 200, expectedUpdatedBody(fixture))
        assertThat(storedTitleAndBoard(fixture.feedId)).containsExactly(NEW_TITLE, fixture.feedBoardId)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @MethodSource("malformedBoardIds")
    @DisplayName(
        "현재 동작: boardId가 Long으로 읽히지 않는 값(숫자가 아닌 문자열·소수·Long 범위 밖·불리언·배열·객체)이면 " +
            "400 C101 '입력값이 올바르지 않습니다'이고 피드가 그대로다"
    )
    fun `현재 동작 - boardId 형식 오류는 400 C101이고 피드가 그대로다`(case: String, boardIdJson: String) {
        val fixture = saveFixture(pinTimes = true)

        val response = patch(fixture, requestJson(boardIdJson))

        assertResponse(response, 400, INVALID_INPUT_BODY)
        assertThat(storedTitleAndBoard(fixture.feedId)).containsExactly(ORIGINAL_TITLE, fixture.feedBoardId)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = [TITLE_ONLY, CONTENT_ONLY, TITLE_AND_CONTENT])
    @DisplayName(
        "현재 동작: 한 번도 수정하지 않은 피드의 제목·내용을 바꾼 PATCH 응답 updatedAt은 수정 전 값이라 createdAt과 같고, " +
            "이어지는 상세 조회의 updatedAt은 저장된 새 수정 시각이다"
    )
    fun `현재 동작 - 첫 수정 PATCH 응답의 updatedAt은 createdAt과 같고 상세 조회는 새 값이다`(requestJson: String) {
        val fixture = saveFixture(pinTimes = false)
        val createdAt = timeColumn("created_at", fixture.feedId)
        assertThat(timeColumn("updated_at", fixture.feedId)).isEqualTo(createdAt)

        val patched = patch(fixture, requestJson).then().statusCode(200).extract().jsonPath()
        val fetched = RestAssured.get(PATH, fixture.feedId).then().statusCode(200).extract().jsonPath()

        assertThat(patched.getString("data.updatedAt")).isEqualTo(patched.getString("data.createdAt"))
        assertThat(LocalDateTime.parse(patched.getString("data.updatedAt"))).isEqualTo(createdAt)
        assertThat(LocalDateTime.parse(fetched.getString("data.updatedAt")))
            .isEqualTo(timeColumn("updated_at", fixture.feedId))
            .isAfter(createdAt)
    }

    private fun saveFixture(pinTimes: Boolean): Fixture {
        val otherBoard = createAndSaveBoard(OTHER_BOARD_TITLE, "other.png")
        val spacerBoard = createAndSaveBoard("빈 게시판", "spacer.png")
        val feedBoard = createAndSaveBoard(FEED_BOARD_TITLE, "feed.png")
        assertThat(listOf(otherBoard.id, spacerBoard.id)).containsExactly(OTHER_BOARD_ID, SPACER_BOARD_ID)
        val author = createAndSaveMember(AUTHOR_ID, AUTHOR_NICKNAME, "author@example.com", "author-social")
        feedJpaRepository.save(FeedJpaEntity(title = "간격 피드", content = "간격", member = author, board = otherBoard))
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = ORIGINAL_TITLE, content = ORIGINAL_CONTENT, member = author, board = feedBoard)
        )
        if (pinTimes) jdbcTemplate.update(UPDATE_FEED_TIMES, STORED_CREATED_AT, STORED_UPDATED_AT, feed.id)
        return Fixture(author.id, feed.id!!, feedBoard.id!!)
    }

    private fun patch(fixture: Fixture, requestJson: String): Response =
        RestAssured.given()
            .headers(createAuthHeaders(fixture.authorPk))
            .contentType(ContentType.MULTIPART)
            .multiPart(
                MultiPartSpecBuilder(requestJson).controlName("request").mimeType("application/json")
                    .charset(Charsets.UTF_8).build()
            )
            .`when`()
            .patch(PATH, fixture.feedId)

    private fun requestJson(boardIdJson: String?): String =
        if (boardIdJson == null) """{"title":"$NEW_TITLE"}""" else """{"title":"$NEW_TITLE","boardId":$boardIdJson}"""

    private fun assertResponse(response: Response, status: Int, body: String) {
        assertThat(response.statusCode).isEqualTo(status)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), Charsets.UTF_8)).isEqualTo(body)
    }

    private fun expectedUpdatedBody(fixture: Fixture): String =
        """{"message":"피드가 성공적으로 수정되었습니다.","data":{"id":${fixture.feedId},""" +
            """"author":{"memberId":"$AUTHOR_ID","nickname":"$AUTHOR_NICKNAME","profileImage":"","role":null},""" +
            """"boardId":${fixture.feedBoardId},"boardTitle":"$FEED_BOARD_TITLE",""" +
            """"createdAt":"$STORED_CREATED_AT_JSON","updatedAt":"$STORED_UPDATED_AT_JSON",""" +
            """"title":"$NEW_TITLE","content":"$ORIGINAL_CONTENT","images":[],"tags":[],""" +
            """"likeCount":0,"isLiked":false,"commentCount":0}}"""

    private fun storedTitleAndBoard(feedId: Long): List<Any> {
        val row = jdbcTemplate.queryForMap(SELECT_TITLE_AND_BOARD, feedId)
        return listOf(row["title"]!!, (row["board_id"] as Number).toLong())
    }

    private fun timeColumn(column: String, feedId: Long): LocalDateTime =
        jdbcTemplate.queryForObject("SELECT $column FROM feed WHERE id = ?", LocalDateTime::class.java, feedId)!!

    private data class Fixture(val authorPk: Long, val feedId: Long, val feedBoardId: Long)

    companion object {
        private const val PATH = "/api/v1/feeds/{feedId}"
        private const val OTHER_BOARD_ID = 1L
        private const val SPACER_BOARD_ID = 2L
        private const val OTHER_BOARD_TITLE = "다른 게시판"
        private const val FEED_BOARD_TITLE = "원래 게시판"
        private const val AUTHOR_ID = "feedauthor"
        private const val AUTHOR_NICKNAME = "작성자"
        private const val ORIGINAL_TITLE = "원래 제목"
        private const val ORIGINAL_CONTENT = "원래 내용"
        private const val NEW_TITLE = "새 제목"
        private const val TITLE_ONLY = """{"title":"새 제목"}"""
        private const val CONTENT_ONLY = """{"content":"새 내용"}"""
        private const val TITLE_AND_CONTENT = """{"title":"새 제목","content":"새 내용"}"""
        private const val UPDATE_FEED_TIMES = "UPDATE feed SET created_at = ?, updated_at = ? WHERE id = ?"
        private const val SELECT_TITLE_AND_BOARD = "SELECT title, board_id FROM feed WHERE id = ?"
        private const val STORED_CREATED_AT_JSON = "2001-02-01T10:00:00.34"
        private const val STORED_UPDATED_AT_JSON = "2001-03-01T11:00:00.12"
        private val STORED_CREATED_AT: LocalDateTime = LocalDateTime.of(2001, 2, 1, 10, 0, 0, 340_000_000)
        private val STORED_UPDATED_AT: LocalDateTime = LocalDateTime.of(2001, 3, 1, 11, 0, 0, 120_000_000)
        private val INVALID_INPUT_BODY =
            """{"code":"${CommonErrorCode.INVALID_INPUT.code}","message":"${CommonErrorCode.INVALID_INPUT.message}"}"""

        @JvmStatic
        fun ignoredBoardIds(): List<Arguments> = listOf(
            Arguments.of("생략", null),
            Arguments.of("null", "null"),
            Arguments.of("다른 게시판", "$OTHER_BOARD_ID"),
            Arguments.of("없는 게시판", "999999"),
            Arguments.of("0", "0"),
            Arguments.of("음수", "-1"),
            Arguments.of("Long 최댓값", "${Long.MAX_VALUE}"),
            Arguments.of("숫자 문자열", "\"$SPACER_BOARD_ID\""),
            Arguments.of("빈 문자열", "\"\"")
        )

        @JvmStatic
        fun malformedBoardIds(): List<Arguments> = listOf(
            Arguments.of("숫자가 아닌 문자열", "\"abc\""),
            Arguments.of("소수", "1.5"),
            Arguments.of("Long 범위 초과", "9223372036854775808"),
            Arguments.of("Long 범위 미만", "-9223372036854775809"),
            Arguments.of("불리언", "true"),
            Arguments.of("배열", "[$OTHER_BOARD_ID]"),
            Arguments.of("객체", """{"id":$OTHER_BOARD_ID}""")
        )
    }
}
