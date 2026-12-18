package com.example.mykku.like.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedCommentJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeFeedCommentJpaRepository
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

@DisplayName("피드 댓글 좋아요 API 통합 테스트")
class LikeFeedCommentControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var likeFeedCommentJpaRepository: LikeFeedCommentJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val author: MemberJpaEntity by lazy { createMember("cmtauthor") }

    private val feed: FeedJpaEntity by lazy {
        feedJpaRepository.save(
            FeedJpaEntity(title = "댓글 피드", content = "댓글 피드 내용", board = createAndSaveBoard(), member = author)
        )
    }

    @BeforeEach
    fun separateMemberIdsFromTargetIds() {
        createAndSaveMember(memberId = "idspacer", email = "idspacer@example.com", socialId = "idspacer")
    }

    @Test
    @DisplayName("피드 댓글 좋아요 - 정상 케이스")
    fun `likeFeedComment - 200이고 data는 좋아요 레코드 id와 문자열 memberId와 feedCommentId이며 요청 회원의 그 댓글 행이 하나 생긴다`() {
        val liker = createMember("cmtliker")
        val comment = saveComment("좋아요 댓글")
        val existingLikes = listOf(saveLike(liker, saveComment("다른 댓글")), saveLike(createMember("cmtother"), comment))

        val likeId = likeComment(liker, comment.id!!)
            .statusCode(200)
            .body("message", equalTo("댓글 좋아요가 성공적으로 처리되었습니다."))
            .body("data.keySet()", containsInAnyOrder("id", "memberId", "feedCommentId"))
            .body("data.memberId", equalTo(liker.memberId))
            .body("data.feedCommentId", equalTo(comment.id!!.toInt()))
            .extract().jsonPath().getLong("data.id")

        assertThat(likeRows())
            .containsExactlyInAnyOrderElementsOf(existingLikes.map(::rowOf) + LikeRow(likeId, liker.id, comment.id!!))
    }

    @Test
    @DisplayName("피드 댓글 좋아요 - 답글")
    fun `likeFeedComment - 답글도 같은 경로로 좋아요하면 200이고 그 답글 행이 생긴다`() {
        val liker = createMember("replyliker")
        val reply = saveComment("답글", parent = saveComment("부모 댓글"))

        likeComment(liker, reply.id!!)
            .statusCode(200)
            .body("data.feedCommentId", equalTo(reply.id!!.toInt()))

        assertThat(likeRows().map { it.memberId to it.feedCommentId }).containsExactly(liker.id to reply.id!!)
    }

    @Test
    @DisplayName("피드 댓글 좋아요 - 프로필(아이디)을 설정하지 않은 회원")
    fun `likeFeedComment - memberId가 없는 회원도 200이고 data의 memberId는 null이다`() {
        val liker = createAndSaveMember(memberId = null, email = "nomemberid@example.com", socialId = "nomemberid")
        val comment = saveComment("좋아요 댓글")

        likeComment(liker, comment.id!!)
            .statusCode(200)
            .body("data", hasKey("memberId"))
            .body("data.memberId", nullValue())
            .body("data.feedCommentId", equalTo(comment.id!!.toInt()))

        assertThat(likeRows().map { it.memberId to it.feedCommentId }).containsExactly(liker.id to comment.id!!)
    }

    @Test
    @DisplayName("피드 댓글 좋아요 - 이미 좋아요한 댓글")
    fun `likeFeedComment - 이미 좋아요한 댓글이면 400 LK103이고 좋아요 행은 그대로다`() {
        val liker = createMember("dupcmtliker")
        val comment = saveComment("좋아요 댓글")
        val existing = saveLike(liker, comment)

        likeComment(liker, comment.id!!)
            .statusCode(400)
            .body("code", equalTo(LikeErrorCode.LIKE_FEED_COMMENT_ALREADY_LIKED.code))

        assertThat(likeRows()).containsExactly(rowOf(existing))
    }

    @Test
    @DisplayName("피드 댓글 좋아요 - 존재하지 않는 댓글")
    fun `likeFeedComment - 없는 댓글이면 404 FD002이고 좋아요 행이 생기지 않는다`() {
        val liker = createMember("nocmtliker")

        likeComment(liker, MISSING_ID)
            .statusCode(404)
            .body("code", equalTo(FeedErrorCode.FEED_COMMENT_NOT_FOUND.code))

        assertThat(likeRows()).isEmpty()
    }

    @Test
    @DisplayName("피드 댓글 좋아요 - 인증되지 않은 사용자")
    fun `likeFeedComment - 토큰이 없으면 401 AU201이고 좋아요 행이 생기지 않는다`() {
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
    @DisplayName("피드 댓글 좋아요 취소 - 정상 케이스")
    fun `unlikeFeedComment - 200이고 data는 빈 객체이며 본인의 그 댓글 좋아요만 지워지고 다른 좋아요는 남는다`() {
        val liker = createMember("cmtunliker")
        val comment = saveComment("취소 댓글")
        saveLike(liker, comment)
        val remaining = listOf(saveLike(liker, saveComment("다른 댓글")), saveLike(createMember("cmtunother"), comment))

        unlikeComment(liker, comment.id!!)
            .statusCode(200)
            .body("message", equalTo("댓글 좋아요 해제가 성공적으로 처리되었습니다."))
            .body("data", anEmptyMap<String, Any>())

        assertThat(likeRows()).containsExactlyInAnyOrderElementsOf(remaining.map(::rowOf))
    }

    @Test
    @DisplayName("피드 댓글 좋아요 취소 - 좋아요하지 않은 댓글")
    fun `unlikeFeedComment - 좋아요하지 않은 댓글이면 404 LK003이고 다른 회원의 그 댓글 좋아요는 남는다`() {
        val requester = createMember("cmtnotliker")
        val comment = saveComment("남의 좋아요 댓글")
        val othersLike = saveLike(createMember("cmtotherlk"), comment)

        unlikeComment(requester, comment.id!!)
            .statusCode(404)
            .body("code", equalTo(LikeErrorCode.LIKE_FEED_COMMENT_NOT_FOUND.code))

        assertThat(likeRows()).containsExactly(rowOf(othersLike))
    }

    @Test
    @DisplayName("피드 댓글 좋아요 취소 - 존재하지 않는 댓글")
    fun `unlikeFeedComment - 없는 댓글이면 FD002가 아니라 404 LK003이다`() {
        val requester = createMember("missingcmt")

        unlikeComment(requester, MISSING_ID)
            .statusCode(404)
            .body("code", equalTo(LikeErrorCode.LIKE_FEED_COMMENT_NOT_FOUND.code))
    }

    @Test
    @DisplayName("피드 댓글 좋아요 취소 - 좋아요한 댓글이 삭제된 뒤")
    fun `unlikeFeedComment - 좋아요한 댓글이 삭제되면 좋아요 행도 함께 지워져 FD002가 아니라 404 LK003이다`() {
        val liker = createMember("deletedcmt")
        val comment = saveComment("삭제될 댓글")
        saveLike(liker, comment)
        feedCommentJpaRepository.deleteById(comment.id!!)

        unlikeComment(liker, comment.id!!)
            .statusCode(404)
            .body("code", equalTo(LikeErrorCode.LIKE_FEED_COMMENT_NOT_FOUND.code))

        assertThat(likeRows()).isEmpty()
    }

    @Test
    @DisplayName("피드 댓글 좋아요 취소 - 인증되지 않은 사용자")
    fun `unlikeFeedComment - 토큰이 없으면 401 AU201이고 좋아요 행은 남는다`() {
        val comment = saveComment("좋아요 댓글")
        val like = saveLike(createMember("keptcmtliker"), comment)

        RestAssured.given()
            .`when`()
            .delete(COMMENT_LIKE_PATH, comment.id)
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))

        assertThat(likeRows()).containsExactly(rowOf(like))
    }

    private fun likeComment(member: MemberJpaEntity, feedCommentId: Long): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .post(COMMENT_LIKE_PATH, feedCommentId)
            .then()

    private fun unlikeComment(member: MemberJpaEntity, feedCommentId: Long): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .delete(COMMENT_LIKE_PATH, feedCommentId)
            .then()

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private fun saveComment(content: String, parent: FeedCommentJpaEntity? = null): FeedCommentJpaEntity =
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = content, feed = feed, parentComment = parent, member = author)
        )

    private fun saveLike(member: MemberJpaEntity, comment: FeedCommentJpaEntity): LikeFeedCommentJpaEntity =
        likeFeedCommentJpaRepository.save(LikeFeedCommentJpaEntity(member = member, feedComment = comment))

    private fun rowOf(like: LikeFeedCommentJpaEntity): LikeRow =
        LikeRow(like.id!!, like.member.id, like.feedComment.id!!)

    private fun likeRows(): List<LikeRow> =
        jdbcTemplate.query("SELECT id, member_id, feed_comment_id FROM like_feed_comment") { rs, _ ->
            LikeRow(rs.getLong("id"), rs.getLong("member_id"), rs.getLong("feed_comment_id"))
        }

    private data class LikeRow(val id: Long, val memberId: Long, val feedCommentId: Long)

    private companion object {
        const val COMMENT_LIKE_PATH = "/api/v1/likes/feed-comments/{feedCommentId}"
        const val MISSING_ID = 999999L
    }
}
