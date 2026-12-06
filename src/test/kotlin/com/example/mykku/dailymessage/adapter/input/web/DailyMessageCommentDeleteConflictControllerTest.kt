package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.support.GeneratedKeyHolder
import java.sql.Statement
import java.time.LocalDate

@DisplayName("하루 덕담 댓글 삭제 - 답글이 남은 댓글·답글의 409 C302 현재 동작 통합 테스트 (BUG-18)")
class DailyMessageCommentDeleteConflictControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var dailyMessage: DailyMessageJpaEntity
    private lateinit var author: MemberJpaEntity
    private lateinit var replier: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        offsetMemberPks()
        author = saveMember("dmccfauthor")
        replier = saveMember("dmccfreplier")
        dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "오늘의 덕담", content = "오늘도 좋은 하루!", date = LocalDate.now())
        )
    }

    @Test
    @DisplayName("현재 동작 - 답글 깊이 제한(DM103) 전 모양으로 답글의 답글 행이 남아 있으면 그 부모 답글을 작성자가 지워도 409 C302이고 세 행이 남는다")
    fun `deleteComment - 현재 동작 - 답글의 답글이 남은 답글 삭제는 409 C302이고 세 행이 남는다`() {
        val parent = saveComment(author, "부모 댓글")
        val reply = saveComment(replier, "답글", parent)
        val nestedId = insertLegacyReply(author, reply.id!!)

        ErrorResponseBytes.assertExact(requestDelete(reply.id!!, replier), CommonErrorCode.DATA_INTEGRITY_VIOLATION)

        assertKept(parent.id!!, author.id, null)
        assertKept(reply.id!!, replier.id, parent.id)
        assertKept(nestedId, author.id, reply.id)
    }

    @Test
    @DisplayName("현재 동작 - 답글 작성자가 탈퇴 API로 탈퇴하면 그 답글은 부모 댓글 작성자도 지울 수 없어 403 DM201이고, 부모 댓글 삭제도 409 C302이며 두 행이 남는다")
    fun `deleteComment - 현재 동작 - 탈퇴한 회원의 답글이 남은 댓글은 답글도 부모도 지울 수 없다`() {
        val parent = saveComment(author, "부모 댓글")
        val reply = saveComment(replier, "탈퇴자 답글", parent)
        withdrawByApi(replier)

        val replyDeletion = requestDelete(reply.id!!, author)
        ErrorResponseBytes.assertExact(replyDeletion, DailyMessageErrorCode.COMMENT_FORBIDDEN_ACCESS)
        ErrorResponseBytes.assertExact(requestDelete(parent.id!!, author), CommonErrorCode.DATA_INTEGRITY_VIOLATION)

        assertKept(parent.id!!, author.id, null)
        assertKept(reply.id!!, null, parent.id)
    }

    private fun offsetMemberPks() {
        repeat(MEMBER_PK_OFFSET) { saveMember("dmccfoffset$it") }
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

    private fun insertLegacyReply(member: MemberJpaEntity, parentCommentId: Long): Long {
        val keyHolder = GeneratedKeyHolder()
        jdbcTemplate.update({ connection ->
            connection.prepareStatement(INSERT_REPLY, Statement.RETURN_GENERATED_KEYS).apply {
                setLong(1, dailyMessage.id!!)
                setLong(2, parentCommentId)
                setLong(3, member.id)
            }
        }, keyHolder)
        return checkNotNull(keyHolder.key).toLong()
    }

    private fun withdrawByApi(member: MemberJpaEntity) {
        val response = RestAssured.given().headers(createAuthHeaders(member.id)).`when`().delete("/api/v1/members/me")
        assertThat(response.statusCode).isEqualTo(204)
    }

    private fun requestDelete(commentId: Long, member: MemberJpaEntity): Response =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .delete("/api/v1/daily-messages/comments/{commentId}", commentId)

    private fun assertKept(commentId: Long, memberPk: Long?, parentId: Long?) {
        val saved = dailyMessageCommentJpaRepository.findById(commentId).orElseThrow()
        assertThat(saved.member?.id).isEqualTo(memberPk)
        assertThat(saved.parentComment?.id).isEqualTo(parentId)
        assertThat(saved.dailyMessage.id).isEqualTo(dailyMessage.id)
    }

    companion object {
        private const val MEMBER_PK_OFFSET = 5
        private const val INSERT_REPLY = "INSERT INTO daily_message_comment " +
            "(content, like_count, daily_message_id, parent_comment_id, member_id, created_at, updated_at) " +
            "VALUES ('답글의 답글', 0, ?, ?, ?, NOW(6), NOW(6))"
    }
}
