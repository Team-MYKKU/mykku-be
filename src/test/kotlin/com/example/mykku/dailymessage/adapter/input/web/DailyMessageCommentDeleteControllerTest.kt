package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate

@DisplayName("하루 덕담 댓글 삭제와 답글 FK 통합 테스트")
class DailyMessageCommentDeleteControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    private lateinit var dailyMessage: DailyMessageJpaEntity
    private lateinit var author: MemberJpaEntity
    private lateinit var replier: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        offsetMemberPks()
        author = saveMember("dmcdelauthor")
        replier = saveMember("dmcdelreplier")
        dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "오늘의 덕담", content = "오늘도 좋은 하루!", date = LocalDate.now())
        )
    }

    @Test
    @DisplayName("현재 동작 - 다른 회원의 답글이 남은 댓글을 작성자가 지우면 409 C302이고 댓글과 답글이 모두 남는다")
    fun `deleteComment - 현재 동작 - 다른 회원 답글이 남은 댓글 삭제는 409 C302이고 두 행이 남는다`() {
        val parent = saveComment(author, "부모 댓글")
        val reply = saveComment(replier, "다른 회원 답글", parent)

        requestDelete(parent.id!!, author)
            .statusCode(409)
            .body("code", equalTo(CommonErrorCode.DATA_INTEGRITY_VIOLATION.code))
            .body("message", equalTo(CommonErrorCode.DATA_INTEGRITY_VIOLATION.message))

        assertKept(parent, author, null)
        assertKept(reply, replier, parent.id)
    }

    @Test
    @DisplayName("답글 작성자가 답글을 지운 뒤 댓글 작성자가 댓글을 지우면 둘 다 200이고 그 두 행만 지워진다")
    fun `deleteComment - 답글을 먼저 지우면 댓글도 지워진다`() {
        val kept = saveComment(author, "남는 댓글")
        val parent = saveComment(author, "부모 댓글")
        val reply = saveComment(replier, "다른 회원 답글", parent)

        requestDelete(reply.id!!, replier).statusCode(200).body("message", equalTo(DELETED_MESSAGE))
        requestDelete(parent.id!!, author).statusCode(200).body("message", equalTo(DELETED_MESSAGE))

        assertThat(dailyMessageCommentJpaRepository.findAll().map { it.id }).containsExactly(kept.id)
    }

    private fun offsetMemberPks() {
        repeat(MEMBER_PK_OFFSET) { saveMember("dmcdeloffset$it") }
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

    private fun requestDelete(commentId: Long, member: MemberJpaEntity): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
        .`when`()
            .delete("/api/v1/daily-messages/comments/{commentId}", commentId)
        .then()

    private fun assertKept(comment: DailyMessageCommentJpaEntity, member: MemberJpaEntity, parentId: Long?) {
        val saved = dailyMessageCommentJpaRepository.findById(comment.id!!).orElseThrow()
        assertThat(saved.content).isEqualTo(comment.content)
        assertThat(saved.member?.id).isEqualTo(member.id)
        assertThat(saved.parentComment?.id).isEqualTo(parentId)
    }

    companion object {
        private const val MEMBER_PK_OFFSET = 5
        private const val DELETED_MESSAGE = "댓글이 성공적으로 삭제되었습니다."
    }
}
