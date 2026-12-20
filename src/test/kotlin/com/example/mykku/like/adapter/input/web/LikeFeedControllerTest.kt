package com.example.mykku.like.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeFeedJpaRepository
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

@DisplayName("피드 좋아요 API 통합 테스트")
class LikeFeedControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var likeFeedJpaRepository: LikeFeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val board: BoardJpaEntity by lazy { createAndSaveBoard() }

    private val author: MemberJpaEntity by lazy { createMember("feedauthor") }

    @BeforeEach
    fun separateMemberIdsFromTargetIds() {
        createAndSaveMember(memberId = "idspacer", email = "idspacer@example.com", socialId = "idspacer")
    }

    @Test
    @DisplayName("피드 좋아요 - 정상 케이스")
    fun `likeFeed - 200이고 data는 좋아요 레코드 id와 문자열 memberId와 feedId이며 요청 회원의 그 피드 행이 하나 생긴다`() {
        val liker = createMember("feedliker")
        val feed = saveFeed("좋아요 피드")
        val existingLikes = listOf(saveLike(liker, saveFeed("다른 피드")), saveLike(createMember("feedother"), feed))

        val likeId = likeFeed(liker, feed.id!!)
            .statusCode(200)
            .body("message", equalTo("피드 좋아요가 성공적으로 처리되었습니다."))
            .body("data.keySet()", containsInAnyOrder("id", "memberId", "feedId"))
            .body("data.memberId", equalTo(liker.memberId))
            .body("data.feedId", equalTo(feed.id!!.toInt()))
            .extract().jsonPath().getLong("data.id")

        assertThat(likeRows())
            .containsExactlyInAnyOrderElementsOf(existingLikes.map(::rowOf) + LikeRow(likeId, liker.id, feed.id!!))
    }

    @Test
    @DisplayName("피드 좋아요 - 프로필(아이디)을 설정하지 않은 회원")
    fun `likeFeed - memberId가 없는 회원도 200이고 data의 memberId는 null이다`() {
        val liker = createAndSaveMember(memberId = null, email = "nomemberid@example.com", socialId = "nomemberid")
        val feed = saveFeed("좋아요 피드")

        likeFeed(liker, feed.id!!)
            .statusCode(200)
            .body("data", hasKey("memberId"))
            .body("data.memberId", nullValue())
            .body("data.feedId", equalTo(feed.id!!.toInt()))

        assertThat(likeRows().map { it.memberId to it.feedId }).containsExactly(liker.id to feed.id!!)
    }

    @Test
    @DisplayName("피드 좋아요 - 이미 좋아요한 피드")
    fun `likeFeed - 이미 좋아요한 피드면 400 LK102이고 좋아요 행은 그대로다`() {
        val liker = createMember("dupliker")
        val feed = saveFeed("좋아요 피드")
        val existing = saveLike(liker, feed)

        likeFeed(liker, feed.id!!)
            .statusCode(400)
            .body("code", equalTo(LikeErrorCode.LIKE_FEED_ALREADY_LIKED.code))

        assertThat(likeRows()).containsExactly(rowOf(existing))
    }

    @Test
    @DisplayName("피드 좋아요 - 존재하지 않는 피드")
    fun `likeFeed - 없는 피드면 404 FD001이고 좋아요 행이 생기지 않는다`() {
        val liker = createMember("nofeedliker")

        likeFeed(liker, MISSING_ID)
            .statusCode(404)
            .body("code", equalTo(FeedErrorCode.FEED_NOT_FOUND.code))

        assertThat(likeRows()).isEmpty()
    }

    @Test
    @DisplayName("피드 좋아요 - 인증되지 않은 사용자")
    fun `likeFeed - 토큰이 없으면 401 AU201이고 좋아요 행이 생기지 않는다`() {
        val feed = saveFeed("좋아요 피드")

        RestAssured.given()
            .`when`()
            .post(FEED_LIKE_PATH, feed.id)
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))

        assertThat(likeRows()).isEmpty()
    }

    @Test
    @DisplayName("피드 좋아요 취소 - 정상 케이스")
    fun `unlikeFeed - 200이고 data는 빈 객체이며 본인의 그 피드 좋아요만 지워지고 다른 좋아요는 남는다`() {
        val liker = createMember("unliker")
        val feed = saveFeed("취소 피드")
        saveLike(liker, feed)
        val remaining = listOf(saveLike(liker, saveFeed("다른 피드")), saveLike(createMember("unlikeother"), feed))

        unlikeFeed(liker, feed.id!!)
            .statusCode(200)
            .body("message", equalTo("피드 좋아요 해제가 성공적으로 처리되었습니다."))
            .body("data", anEmptyMap<String, Any>())

        assertThat(likeRows()).containsExactlyInAnyOrderElementsOf(remaining.map(::rowOf))
    }

    @Test
    @DisplayName("피드 좋아요 취소 - 좋아요하지 않은 피드")
    fun `unlikeFeed - 좋아요하지 않은 피드면 404 LK002이고 다른 회원의 그 피드 좋아요는 남는다`() {
        val requester = createMember("notliker")
        val feed = saveFeed("남의 좋아요 피드")
        val othersLike = saveLike(createMember("otherliker"), feed)

        unlikeFeed(requester, feed.id!!)
            .statusCode(404)
            .body("code", equalTo(LikeErrorCode.LIKE_FEED_NOT_FOUND.code))

        assertThat(likeRows()).containsExactly(rowOf(othersLike))
    }

    @Test
    @DisplayName("피드 좋아요 취소 - 존재하지 않는 피드")
    fun `unlikeFeed - 없는 피드면 FD001이 아니라 404 LK002다`() {
        val requester = createMember("missingfeed")

        unlikeFeed(requester, MISSING_ID)
            .statusCode(404)
            .body("code", equalTo(LikeErrorCode.LIKE_FEED_NOT_FOUND.code))
    }

    @Test
    @DisplayName("피드 좋아요 취소 - 좋아요한 피드가 삭제된 뒤")
    fun `unlikeFeed - 좋아요한 피드가 삭제되면 좋아요 행도 함께 지워져 FD001이 아니라 404 LK002다`() {
        val liker = createMember("deletedfeed")
        val feed = saveFeed("삭제될 피드")
        saveLike(liker, feed)
        feedJpaRepository.deleteById(feed.id!!)

        unlikeFeed(liker, feed.id!!)
            .statusCode(404)
            .body("code", equalTo(LikeErrorCode.LIKE_FEED_NOT_FOUND.code))

        assertThat(likeRows()).isEmpty()
    }

    @Test
    @DisplayName("피드 좋아요 취소 - 인증되지 않은 사용자")
    fun `unlikeFeed - 토큰이 없으면 401 AU201이고 좋아요 행은 남는다`() {
        val feed = saveFeed("좋아요 피드")
        val like = saveLike(createMember("keptliker"), feed)

        RestAssured.given()
            .`when`()
            .delete(FEED_LIKE_PATH, feed.id)
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))

        assertThat(likeRows()).containsExactly(rowOf(like))
    }

    private fun likeFeed(member: MemberJpaEntity, feedId: Long): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .post(FEED_LIKE_PATH, feedId)
            .then()

    private fun unlikeFeed(member: MemberJpaEntity, feedId: Long): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .delete(FEED_LIKE_PATH, feedId)
            .then()

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private fun saveFeed(title: String): FeedJpaEntity =
        feedJpaRepository.save(FeedJpaEntity(title = title, content = "$title 내용", board = board, member = author))

    private fun saveLike(member: MemberJpaEntity, feed: FeedJpaEntity): LikeFeedJpaEntity =
        likeFeedJpaRepository.save(LikeFeedJpaEntity(member = member, feed = feed))

    private fun rowOf(like: LikeFeedJpaEntity): LikeRow = LikeRow(like.id!!, like.member.id, like.feed.id!!)

    private fun likeRows(): List<LikeRow> =
        jdbcTemplate.query("SELECT id, member_id, feed_id FROM like_feed") { rs, _ ->
            LikeRow(rs.getLong("id"), rs.getLong("member_id"), rs.getLong("feed_id"))
        }

    private data class LikeRow(val id: Long, val memberId: Long, val feedId: Long)

    private companion object {
        const val FEED_LIKE_PATH = "/api/v1/likes/feeds/{feedId}"
        const val MISSING_ID = 999999L
    }
}
