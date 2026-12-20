package com.example.mykku.like.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.like.adapter.output.persistence.entity.LikeDailyMessageCommentJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeDailyMessageCommentJpaRepository
import com.example.mykku.like.exception.LikeErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.anEmptyMap
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasKey
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate

@DisplayName("하루 덕담 댓글 좋아요 API 통합 테스트")
class LikeDailyMessageCommentControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Autowired
    private lateinit var likeDailyMessageCommentJpaRepository: LikeDailyMessageCommentJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val author: MemberJpaEntity by lazy { createMember("dmauthor") }

    private val dailyMessage: DailyMessageJpaEntity by lazy {
        dailyMessageJpaRepository.save(DailyMessageJpaEntity(title = "오늘의 덕담", content = "좋은 하루", date = MESSAGE_DATE))
    }

    @BeforeEach
    fun separateMemberIdsFromTargetIds() {
        createAndSaveMember(memberId = "idspacer", email = "idspacer@example.com", socialId = "idspacer")
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 - 정상 케이스")
    fun `likeDailyMessageComment - 200이고 data는 좋아요 레코드 id와 문자열 memberId와 댓글 id이며 요청 회원의 그 댓글 행이 하나 생긴다`() {
        val liker = createMember("dmliker")
        val comment = saveComment("좋아요 댓글")
        val existingLikes = listOf(saveLike(liker, saveComment("다른 댓글")), saveLike(createMember("dmother"), comment))

        val likeId = likeComment(liker, comment.id!!)
            .statusCode(200)
            .body("message", equalTo("댓글 좋아요가 성공적으로 처리되었습니다."))
            .body("data.keySet()", containsInAnyOrder("id", "memberId", "dailyMessageCommentId"))
            .body("data.memberId", equalTo(liker.memberId))
            .body("data.dailyMessageCommentId", equalTo(comment.id!!.toInt()))
            .extract().jsonPath().getLong("data.id")

        assertThat(likeRows())
            .containsExactlyInAnyOrderElementsOf(existingLikes.map(::rowOf) + LikeRow(likeId, liker.id, comment.id!!))
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 - 답글")
    fun `likeDailyMessageComment - 답글도 같은 경로로 좋아요하면 200이고 그 답글 행이 생긴다`() {
        val liker = createMember("dmreplyliker")
        val reply = saveComment("답글", parent = saveComment("부모 댓글"))

        likeComment(liker, reply.id!!)
            .statusCode(200)
            .body("data.dailyMessageCommentId", equalTo(reply.id!!.toInt()))

        assertThat(likeRows().map { it.memberId to it.commentId }).containsExactly(liker.id to reply.id!!)
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 - 프로필(아이디)을 설정하지 않은 회원")
    fun `likeDailyMessageComment - memberId가 없는 회원도 200이고 data의 memberId는 null이다`() {
        val liker = createAndSaveMember(memberId = null, email = "nomemberid@example.com", socialId = "nomemberid")
        val comment = saveComment("좋아요 댓글")

        likeComment(liker, comment.id!!)
            .statusCode(200)
            .body("data", hasKey("memberId"))
            .body("data.memberId", nullValue())
            .body("data.dailyMessageCommentId", equalTo(comment.id!!.toInt()))

        assertThat(likeRows().map { it.memberId to it.commentId }).containsExactly(liker.id to comment.id!!)
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 - 이미 좋아요한 댓글")
    fun `likeDailyMessageComment - 이미 좋아요한 댓글이면 400 LK104이고 좋아요 행은 그대로다`() {
        val liker = createMember("dupdmliker")
        val comment = saveComment("좋아요 댓글")
        val existing = saveLike(liker, comment)

        likeComment(liker, comment.id!!)
            .statusCode(400)
            .body("code", equalTo(LikeErrorCode.LIKE_DAILY_MESSAGE_COMMENT_ALREADY_LIKED.code))

        assertThat(likeRows()).containsExactly(rowOf(existing))
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 - 존재하지 않는 댓글")
    fun `likeDailyMessageComment - 없는 댓글이면 404 DM002이고 좋아요 행이 생기지 않는다`() {
        val liker = createMember("nodmliker")

        likeComment(liker, MISSING_ID)
            .statusCode(404)
            .body("code", equalTo(DailyMessageErrorCode.DAILY_MESSAGE_COMMENT_NOT_FOUND.code))

        assertThat(likeRows()).isEmpty()
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 - 인증되지 않은 사용자")
    fun `likeDailyMessageComment - 토큰이 없으면 401 AU201이고 좋아요 행이 생기지 않는다`() {
        val comment = saveComment("좋아요 댓글")

        RestAssured.given()
            .`when`()
            .post(COMMENT_LIKE_PATH, comment.id)
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))

        assertThat(likeRows()).isEmpty()
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 취소 - 정상 케이스")
    fun `unlikeDailyMessageComment - 200이고 data는 빈 객체이며 본인의 그 댓글 좋아요만 지워지고 다른 좋아요는 남는다`() {
        val liker = createMember("dmunliker")
        val comment = saveComment("취소 댓글")
        saveLike(liker, comment)
        val remaining = listOf(saveLike(liker, saveComment("다른 댓글")), saveLike(createMember("dmunother"), comment))

        unlikeComment(liker, comment.id!!)
            .statusCode(200)
            .body("message", equalTo("댓글 좋아요 해제가 성공적으로 처리되었습니다."))
            .body("data", anEmptyMap<String, Any>())

        assertThat(likeRows()).containsExactlyInAnyOrderElementsOf(remaining.map(::rowOf))
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 취소 - 좋아요하지 않은 댓글")
    fun `unlikeDailyMessageComment - 좋아요하지 않은 댓글이면 404 LK004이고 다른 회원의 그 댓글 좋아요는 남는다`() {
        val requester = createMember("dmnotliker")
        val comment = saveComment("남의 좋아요 댓글")
        val othersLike = saveLike(createMember("dmotherlk"), comment)

        unlikeComment(requester, comment.id!!)
            .statusCode(404)
            .body("code", equalTo(LikeErrorCode.LIKE_DAILY_MESSAGE_COMMENT_NOT_FOUND.code))

        assertThat(likeRows()).containsExactly(rowOf(othersLike))
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 취소 - 존재하지 않는 댓글")
    fun `unlikeDailyMessageComment - 없는 댓글이면 DM002가 아니라 404 LK004다`() {
        val requester = createMember("missingdm")

        unlikeComment(requester, MISSING_ID)
            .statusCode(404)
            .body("code", equalTo(LikeErrorCode.LIKE_DAILY_MESSAGE_COMMENT_NOT_FOUND.code))
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 취소 - 좋아요한 댓글이 삭제된 뒤")
    fun `unlikeDailyMessageComment - 좋아요한 댓글이 삭제되면 좋아요 행도 함께 지워져 DM002가 아니라 404 LK004다`() {
        val liker = createMember("deleteddm")
        val comment = saveComment("삭제될 댓글")
        saveLike(liker, comment)
        dailyMessageCommentJpaRepository.deleteById(comment.id!!)

        unlikeComment(liker, comment.id!!)
            .statusCode(404)
            .body("code", equalTo(LikeErrorCode.LIKE_DAILY_MESSAGE_COMMENT_NOT_FOUND.code))

        assertThat(likeRows()).isEmpty()
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 취소 - 인증되지 않은 사용자")
    fun `unlikeDailyMessageComment - 토큰이 없으면 401 AU201이고 좋아요 행은 남는다`() {
        val comment = saveComment("좋아요 댓글")
        val like = saveLike(createMember("keptdmliker"), comment)

        RestAssured.given()
            .`when`()
            .delete(COMMENT_LIKE_PATH, comment.id)
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))

        assertThat(likeRows()).containsExactly(rowOf(like))
    }

    private fun likeComment(member: MemberJpaEntity, commentId: Long): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .post(COMMENT_LIKE_PATH, commentId)
            .then()

    private fun unlikeComment(member: MemberJpaEntity, commentId: Long): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .delete(COMMENT_LIKE_PATH, commentId)
            .then()

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private fun saveComment(
        content: String,
        parent: DailyMessageCommentJpaEntity? = null
    ): DailyMessageCommentJpaEntity {
        val comment = DailyMessageCommentJpaEntity(
            content = content,
            dailyMessage = dailyMessage,
            parentComment = parent,
            member = author
        )
        return dailyMessageCommentJpaRepository.save(comment)
    }

    private fun saveLike(
        member: MemberJpaEntity,
        comment: DailyMessageCommentJpaEntity
    ): LikeDailyMessageCommentJpaEntity =
        likeDailyMessageCommentJpaRepository.save(
            LikeDailyMessageCommentJpaEntity(member = member, dailyMessageComment = comment)
        )

    private fun rowOf(like: LikeDailyMessageCommentJpaEntity): LikeRow =
        LikeRow(like.id!!, like.member.id, like.dailyMessageComment.id!!)

    private fun likeRows(): List<LikeRow> =
        jdbcTemplate.query(LIKE_ROWS_QUERY) { rs, _ ->
            LikeRow(rs.getLong("id"), rs.getLong("member_id"), rs.getLong("daily_message_comment_id"))
        }

    private data class LikeRow(val id: Long, val memberId: Long, val commentId: Long)

    private companion object {
        const val COMMENT_LIKE_PATH = "/api/v1/likes/daily-message-comments/{dailyMessageCommentId}"
        const val MISSING_ID = 999999L
        const val LIKE_ROWS_QUERY = "SELECT id, member_id, daily_message_comment_id FROM like_daily_message_comment"
        val MESSAGE_DATE: LocalDate = LocalDate.of(2026, 1, 15)
    }
}
