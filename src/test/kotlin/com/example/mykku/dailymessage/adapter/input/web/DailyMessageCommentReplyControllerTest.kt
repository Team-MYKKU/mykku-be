package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate

@DisplayName("하루 덕담 답글 작성 통합 테스트")
class DailyMessageCommentReplyControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("답글 생성 - 같은 덕담 최상위 댓글이 부모면 200·replies 빈 배열·replyCount 0·likeCount 0·isLiked false이고 그 부모 아래 저장된다")
    fun `createComment - 같은 덕담 최상위 댓글을 부모로 준 답글은 200이고 집계가 0이며 부모 아래에 저장된다`() {
        val scenario = saveScenario()

        val replyId = requestCreate(scenario.target.id!!, scenario.parent.id, REPLY_CONTENT, scenario.author)
            .statusCode(200)
            .body("data.content", equalTo(REPLY_CONTENT))
            .body("data.author.memberId", equalTo(scenario.author.memberId))
            .body("data.replies.size()", equalTo(0))
            .body("data.replyCount", equalTo(0))
            .body("data.likeCount", equalTo(0))
            .body("data.isLiked", equalTo(false))
            .extract().path<Int>("data.id")

        assertSavedReply(replyId.toLong(), scenario)
    }

    @Test
    @DisplayName("답글 생성 - 만든 답글은 이후 덕담 댓글 목록에서 최상위 댓글이 아니라 부모 댓글의 replies에 들어가고 부모 replyCount가 1이다")
    fun `createComment - 만든 답글은 이후 목록에서 부모 댓글의 replies에 들어간다`() {
        val scenario = saveScenario()
        val replyId = requestCreate(scenario.target.id!!, scenario.parent.id, REPLY_CONTENT, scenario.author)
            .statusCode(200)
            .extract().path<Int>("data.id")

        getComments(scenario.target.id!!)
            .body("data.comments.id", contains(scenario.parent.id!!.toInt()))
            .body("data.comments[0].replies.id", contains(replyId))
            .body("data.comments[0].replies[0].content", equalTo(REPLY_CONTENT))
            .body("data.comments[0].replyCount", equalTo(1))
            .body("data.totalElements", equalTo(1))
    }

    @Test
    @DisplayName("답글 생성 - 다른 덕담의 최상위 댓글을 부모로 주면 404 DM002이고 댓글 행이 늘지 않는다")
    fun `createComment - 다른 덕담의 댓글을 부모로 주면 404 DM002이고 댓글이 생기지 않는다`() {
        val scenario = saveScenario()

        requestCreate(scenario.target.id!!, scenario.otherComment.id, REPLY_CONTENT, scenario.author)
            .statusCode(404)
            .body("code", equalTo(DailyMessageErrorCode.DAILY_MESSAGE_COMMENT_NOT_FOUND.code))

        assertThat(dailyMessageCommentJpaRepository.count()).isEqualTo(SCENARIO_COMMENT_COUNT)
    }

    @Test
    @DisplayName("답글 생성 - 없는 댓글 id를 부모로 주면 404 DM002이고 댓글 행이 늘지 않는다")
    fun `createComment - 없는 부모 댓글이면 404 DM002이고 댓글이 생기지 않는다`() {
        val scenario = saveScenario()

        requestCreate(scenario.target.id!!, MISSING_ID, REPLY_CONTENT, scenario.author)
            .statusCode(404)
            .body("code", equalTo(DailyMessageErrorCode.DAILY_MESSAGE_COMMENT_NOT_FOUND.code))

        assertThat(dailyMessageCommentJpaRepository.count()).isEqualTo(SCENARIO_COMMENT_COUNT)
    }

    @Test
    @DisplayName("답글 생성 - 없는 덕담 경로로 보내면 있는 최상위 댓글을 부모로 줘도 부모 검사보다 먼저 404 DM001이고 댓글 행이 늘지 않는다")
    fun `createComment - 없는 덕담이면 부모 댓글이 있어도 404 DM001이고 댓글이 생기지 않는다`() {
        val scenario = saveScenario()

        requestCreate(MISSING_ID, scenario.parent.id, REPLY_CONTENT, scenario.author)
            .statusCode(404)
            .body("code", equalTo(DailyMessageErrorCode.DAILY_MESSAGE_NOT_FOUND.code))

        assertThat(dailyMessageCommentJpaRepository.count()).isEqualTo(SCENARIO_COMMENT_COUNT)
    }

    @Test
    @DisplayName("답글 생성 - 프로필·덕담·부모 검사를 통과한 1001자 답글은 400 DM102이고 댓글 행이 늘지 않는다")
    fun `createComment - 1001자 답글은 400 DM102이고 댓글이 생기지 않는다`() {
        val scenario = saveScenario()

        requestCreate(scenario.target.id!!, scenario.parent.id, TOO_LONG_CONTENT, scenario.author)
            .statusCode(400)
            .body("code", equalTo(DailyMessageErrorCode.DAILY_MESSAGE_COMMENT_CONTENT_TOO_LONG.code))

        assertThat(dailyMessageCommentJpaRepository.count()).isEqualTo(SCENARIO_COMMENT_COUNT)
    }

    private fun saveScenario(): ReplyScenario {
        val author = createAndSaveMember(memberId = "dmreplyauthor", email = "dmreplyauthor@example.com")
        val other = saveDailyMessage("다른 덕담")
        val target = saveDailyMessage("답글 덕담")
        val otherComment = saveComment(other, author, "다른 덕담 댓글")
        saveComment(other, author, "다른 덕담 둘째 댓글")
        val parent = saveComment(target, author, "부모 댓글")
        return ReplyScenario(author = author, target = target, otherComment = otherComment, parent = parent)
    }

    private fun saveDailyMessage(title: String): DailyMessageJpaEntity =
        dailyMessageJpaRepository.save(DailyMessageJpaEntity(title = title, content = "내용", date = LocalDate.now()))

    private fun saveComment(
        dailyMessage: DailyMessageJpaEntity,
        author: MemberJpaEntity,
        content: String
    ): DailyMessageCommentJpaEntity = dailyMessageCommentJpaRepository.save(
        DailyMessageCommentJpaEntity(content = content, dailyMessage = dailyMessage, member = author)
    )

    private fun assertSavedReply(replyId: Long, scenario: ReplyScenario) {
        val row = jdbcTemplate.queryForMap(SELECT_COMMENT, replyId)
        assertThat(row["content"]).isEqualTo(REPLY_CONTENT)
        assertThat(row["daily_message_id"]).isEqualTo(scenario.target.id)
        assertThat(row["parent_comment_id"]).isEqualTo(scenario.parent.id)
        assertThat(row["member_id"]).isEqualTo(scenario.author.id)
        assertThat(dailyMessageCommentJpaRepository.count()).isEqualTo(SCENARIO_COMMENT_COUNT + 1)
    }

    private fun requestCreate(
        dailyMessageId: Long,
        parentCommentId: Long?,
        content: String,
        member: MemberJpaEntity
    ): ValidatableResponse = RestAssured.given()
        .headers(createAuthHeaders(member.id))
        .contentType(ContentType.JSON)
        .body(CreateDailyMessageCommentRequest(content = content, parentCommentId = parentCommentId))
        .`when`()
        .post("/api/v1/daily-messages/{dailyMessageId}/comments", dailyMessageId)
        .then()

    private fun getComments(dailyMessageId: Long): ValidatableResponse = RestAssured.given()
        .`when`()
        .get("/api/v1/daily-messages/{dailyMessageId}/comments", dailyMessageId)
        .then()
        .statusCode(200)

    private data class ReplyScenario(
        val author: MemberJpaEntity,
        val target: DailyMessageJpaEntity,
        val otherComment: DailyMessageCommentJpaEntity,
        val parent: DailyMessageCommentJpaEntity
    )

    private companion object {
        const val MISSING_ID = 999_999L
        const val SCENARIO_COMMENT_COUNT = 3L
        const val REPLY_CONTENT = "부모 댓글에 단 답글"
        const val SELECT_COMMENT =
            "SELECT content, daily_message_id, parent_comment_id, member_id FROM daily_message_comment WHERE id = ?"
        val TOO_LONG_CONTENT = "a".repeat(1001)
    }
}
