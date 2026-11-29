package com.example.mykku.admin.adapter.input.web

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
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate

@DisplayName("AdminDailyMessageApiController 삭제 통합 테스트 - 댓글·댓글 좋아요가 있는 덕담과 답글이 달린 덕담")
class AdminDailyMessageDeleteApiControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String
    private lateinit var member: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        member = createAndSaveMember()
    }

    @Test
    @DisplayName("답글 없이 최상위 댓글과 댓글 좋아요만 있는 덕담을 지우면 200이고, 그 덕담의 댓글·좋아요만 함께 지워진다")
    fun `delete - 최상위 댓글과 좋아요는 덕담과 함께 지워지고 다른 덕담의 것은 남는다`() {
        val kept = saveDailyMessage(LocalDate.of(2026, 8, 1))
        val keptComment = saveLikedComment(kept, null)
        val target = saveDailyMessage(LocalDate.of(2026, 8, 2))
        saveLikedComment(target, null)
        saveLikedComment(target, null)

        deleteDailyMessage(target.id!!)
            .statusCode(200)
            .body("message", equalTo("데일리 메시지가 삭제되었습니다"))

        assertThat(dailyMessageJpaRepository.findAll().map { it.id }).containsExactly(kept.id)
        assertThat(commentIds()).containsExactly(keptComment.id)
        assertThat(likedCommentIds()).containsExactly(keptComment.id)
    }

    @Test
    @DisplayName("현재 동작 - 답글이 달린 덕담을 지우면 409 C302이고, 덕담·댓글·답글·댓글 좋아요가 모두 남는다 (BUG-14)")
    fun `delete - 현재 동작 - 답글이 달린 덕담은 409 C302이고 지워지지 않는다`() {
        val target = saveDailyMessage(LocalDate.of(2026, 8, 2))
        val parent = saveLikedComment(target, null)
        val reply = saveLikedComment(target, parent)

        deleteDailyMessage(target.id!!)
            .statusCode(409)
            .body("code", equalTo(CommonErrorCode.DATA_INTEGRITY_VIOLATION.code))

        assertThat(dailyMessageJpaRepository.existsById(target.id!!)).isTrue()
        assertThat(commentIds()).containsExactlyInAnyOrder(parent.id, reply.id)
        assertThat(likedCommentIds()).containsExactlyInAnyOrder(parent.id, reply.id)
    }

    private fun deleteDailyMessage(id: Long): ValidatableResponse {
        return RestAssured.given()
            .sessionId(adminSessionId)
            .`when`()
            .delete("/admin/api/v1/dailymessages/{id}", id)
            .then()
    }

    private fun saveDailyMessage(date: LocalDate): DailyMessageJpaEntity {
        return dailyMessageJpaRepository.save(DailyMessageJpaEntity(title = "덕담 $date", content = "내용", date = date))
    }

    private fun saveLikedComment(
        dailyMessage: DailyMessageJpaEntity,
        parent: DailyMessageCommentJpaEntity?
    ): DailyMessageCommentJpaEntity {
        val comment = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(
                content = "댓글",
                dailyMessage = dailyMessage,
                member = member,
                parentComment = parent
            )
        )
        likeComment(comment)
        return comment
    }

    private fun likeComment(comment: DailyMessageCommentJpaEntity) {
        jdbcTemplate.update(
            "INSERT INTO like_daily_message_comment (member_id, daily_message_comment_id, created_at, updated_at) " +
                "VALUES (?, ?, NOW(), NOW())",
            member.id,
            comment.id
        )
    }

    private fun commentIds(): List<Long?> {
        return dailyMessageCommentJpaRepository.findAll().map { it.id }
    }

    private fun likedCommentIds(): List<Long> {
        return jdbcTemplate.queryForList(
            "SELECT daily_message_comment_id FROM like_daily_message_comment",
            Long::class.java
        ).requireNoNulls()
    }
}
