package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.domain.entity.DailyMessageComment
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate

@DisplayName("하루 덕담 댓글 수정·삭제 소유자 검사 통합 테스트")
class DailyMessageCommentOwnershipControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    private lateinit var dailyMessage: DailyMessageJpaEntity
    private lateinit var author: MemberJpaEntity
    private lateinit var other: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        offsetMemberPks()
        author = saveMember("dmcownauthor")
        other = saveMember("dmcownother")
        dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "오늘의 덕담", content = "오늘도 좋은 하루!", date = LocalDate.now())
        )
    }

    @Test
    @DisplayName("댓글 수정 - DB에 있는 다른 회원의 토큰으로 수정하면 403 DM201이고 댓글 내용과 작성자가 그대로다")
    fun `updateComment - 다른 회원은 댓글을 수정할 수 없고 행이 그대로다`() {
        val comment = saveComment(author, "원래 댓글")

        assertForbidden(requestUpdate(comment.id!!, other, UPDATED_CONTENT))

        assertKept(comment, author.id, null)
    }

    @Test
    @DisplayName("답글 수정·삭제 - 부모 댓글 작성자와 다른 회원 누구의 토큰으로도 403 DM201이고 답글의 내용·작성자·부모가 그대로다")
    fun `updateComment와 deleteComment - 부모 댓글 작성자도 다른 회원도 남의 답글을 수정하거나 삭제할 수 없다`() {
        val replier = saveMember("dmcownreplier")
        val parent = saveComment(author, "부모 댓글")
        val reply = saveComment(replier, "남의 답글", parent)

        listOf(author, other).forEach { member ->
            assertForbidden(requestUpdate(reply.id!!, member, UPDATED_CONTENT))
            assertForbidden(requestDelete(reply.id!!, member))
        }

        assertKept(reply, replier.id, parent.id)
    }

    @Test
    @DisplayName("작성자가 탈퇴 API로 탈퇴해 작성자가 NULL인 댓글은 다른 회원이 수정·삭제해도 403 DM201이고 내용과 NULL 작성자가 그대로다")
    fun `탈퇴한 작성자의 댓글은 다른 회원이 수정하거나 삭제할 수 없다`() {
        val comment = saveComment(author, "탈퇴자 댓글")
        withdrawByApi(author)

        assertForbidden(requestUpdate(comment.id!!, other, UPDATED_CONTENT))
        assertForbidden(requestDelete(comment.id!!, other))

        assertKept(comment, null, null)
    }

    @Test
    @DisplayName("작성자가 탈퇴 API로 탈퇴한 답글은 부모 댓글 작성자와 다른 회원 누구의 토큰으로도 수정·삭제가 403 DM201이고 답글이 그대로다")
    fun `탈퇴한 작성자의 답글은 부모 댓글 작성자도 다른 회원도 수정하거나 삭제할 수 없다`() {
        val replier = saveMember("dmcownwdreplier")
        val parent = saveComment(author, "부모 댓글")
        val reply = saveComment(replier, "탈퇴자 답글", parent)
        withdrawByApi(replier)

        listOf(author, other).forEach { member ->
            assertForbidden(requestUpdate(reply.id!!, member, UPDATED_CONTENT))
            assertForbidden(requestDelete(reply.id!!, member))
        }

        assertKept(reply, null, parent.id)
    }

    @Test
    @DisplayName("댓글 수정 - 작성자가 보내면 400 DM102인 1001자 내용도 다른 회원이 보내면 길이 검사 전에 403 DM201이고 내용이 그대로다")
    fun `updateComment - 소유자 검사가 내용 길이 검사보다 먼저다`() {
        val comment = saveComment(author, "원래 댓글")
        val tooLong = "a".repeat(DailyMessageComment.CONTENT_MAX_LENGTH + 1)

        assertForbidden(requestUpdate(comment.id!!, other, tooLong))
        requestUpdate(comment.id!!, author, tooLong)
            .statusCode(400)
            .body("code", equalTo(DailyMessageErrorCode.DAILY_MESSAGE_COMMENT_CONTENT_TOO_LONG.code))

        assertKept(comment, author.id, null)
    }

    @Test
    @DisplayName("댓글 삭제 - 답글이 달린 댓글을 답글 작성자나 다른 회원이 지우면 답글 FK 검사 전에 403 DM201이고 댓글과 답글이 남는다")
    fun `deleteComment - 소유자 검사가 답글 FK 검사보다 먼저다`() {
        val replier = saveMember("dmcownfkreplier")
        val parent = saveComment(author, "부모 댓글")
        val reply = saveComment(replier, "답글", parent)

        listOf(replier, other).forEach { assertForbidden(requestDelete(parent.id!!, it)) }

        assertKept(parent, author.id, null)
        assertKept(reply, replier.id, parent.id)
    }

    @Test
    @DisplayName("없는 댓글 id로 수정·삭제하면 404 DM002이고 요청자의 기존 댓글 내용과 댓글 수가 그대로다")
    fun `updateComment와 deleteComment - 없는 댓글이면 404 DM002이고 기존 댓글이 그대로다`() {
        val comment = saveComment(author, "원래 댓글")

        assertNotFound(requestUpdate(MISSING_COMMENT_ID, author, UPDATED_CONTENT))
        assertNotFound(requestDelete(MISSING_COMMENT_ID, author))

        assertKept(comment, author.id, null)
        assertThat(dailyMessageCommentJpaRepository.count()).isEqualTo(1)
    }

    private fun offsetMemberPks() {
        repeat(MEMBER_PK_OFFSET) { saveMember("dmcownoffset$it") }
    }

    private fun saveMember(name: String): MemberJpaEntity =
        createAndSaveMember(memberId = name, email = "$name@example.com", socialId = name)

    private fun saveComment(
        member: MemberJpaEntity,
        content: String,
        parent: DailyMessageCommentJpaEntity? = null
    ): DailyMessageCommentJpaEntity = dailyMessageCommentJpaRepository.save(
        DailyMessageCommentJpaEntity(
            content = content,
            dailyMessage = dailyMessage,
            member = member,
            parentComment = parent
        )
    )

    private fun withdrawByApi(member: MemberJpaEntity) {
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
        .`when`()
            .delete("/api/v1/members/me")
        .then()
            .statusCode(204)
    }

    private fun requestUpdate(commentId: Long, member: MemberJpaEntity, content: String): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .contentType(ContentType.JSON)
            .body(UpdateDailyMessageCommentRequest(content = content))
        .`when`()
            .put("/api/v1/daily-messages/comments/{commentId}", commentId)
        .then()

    private fun requestDelete(commentId: Long, member: MemberJpaEntity): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
        .`when`()
            .delete("/api/v1/daily-messages/comments/{commentId}", commentId)
        .then()

    private fun assertForbidden(response: ValidatableResponse) {
        response.statusCode(403).body("code", equalTo(DailyMessageErrorCode.COMMENT_FORBIDDEN_ACCESS.code))
    }

    private fun assertNotFound(response: ValidatableResponse) {
        response.statusCode(404).body("code", equalTo(DailyMessageErrorCode.DAILY_MESSAGE_COMMENT_NOT_FOUND.code))
    }

    private fun assertKept(comment: DailyMessageCommentJpaEntity, memberPk: Long?, parentId: Long?) {
        val saved = dailyMessageCommentJpaRepository.findById(comment.id!!).orElseThrow()
        assertThat(saved.content).isEqualTo(comment.content)
        assertThat(saved.member?.id).isEqualTo(memberPk)
        assertThat(saved.parentComment?.id).isEqualTo(parentId)
    }

    companion object {
        private const val MEMBER_PK_OFFSET = 5
        private const val MISSING_COMMENT_ID = 999_999L
        private const val UPDATED_CONTENT = "수정한 댓글"
    }
}
