package com.example.mykku.auth.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeFeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.JwtTestTokens
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("MemberArgumentResolver 통합 테스트")
class MemberArgumentResolverTest : BaseControllerTest() {

    @Autowired
    private lateinit var tokenProvider: TokenProvider

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var likeFeedJpaRepository: LikeFeedJpaRepository

    @Test
    fun `리프레시 토큰을 Authorization 헤더로 보내면 401을 반환한다`() {
        val member = createAndSaveMember(memberId = "refreshasbearer", email = "refreshasbearer@example.com")
        val refreshToken = tokenProvider.generateRefreshToken(member.id)

        RestAssured.given()
            .header("Authorization", "Bearer $refreshToken")
            .`when`()
            .get("/api/v1/members/me")
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
    }

    @Test
    fun `액세스 토큰을 Authorization 헤더로 보내면 200을 반환한다`() {
        val member = createAndSaveMember(memberId = "accessasbearer", email = "accessasbearer@example.com")
        val accessToken = tokenProvider.generateAccessToken(member.id, member.email)

        RestAssured.given()
            .header("Authorization", "Bearer $accessToken")
            .`when`()
            .get("/api/v1/members/me")
            .then()
            .statusCode(200)
            .body("data.memberId", equalTo(member.memberId))
    }

    @Test
    fun `선택 인증에 좋아요한 회원의 유효한 액세스 토큰을 보내면 회원으로 처리해 isLiked=true다`() {
        val liker = createLiker()
        val feedId = createFeedLikedBy(liker)

        getFeedDetail(feedId, getBearerToken(liker.id))
            .statusCode(200)
            .body("data.isLiked", equalTo(true))
            .body("data.likeCount", equalTo(1))
    }

    @Test
    fun `선택 인증에 위조 문자열 토큰을 보내면 비로그인으로 처리해 200과 isLiked=false다`() {
        val feedId = createFeedLikedBy(createLiker())

        getFeedDetail(feedId, JwtTestTokens.bearer("not-a-jwt"))
            .statusCode(200)
            .body("data.isLiked", equalTo(false))
            .body("data.likeCount", equalTo(1))
    }

    @Test
    fun `선택 인증에 좋아요한 회원의 만료 액세스 토큰을 보내면 비로그인으로 처리해 200과 isLiked=false다`() {
        val liker = createLiker()
        val feedId = createFeedLikedBy(liker)

        getFeedDetail(feedId, JwtTestTokens.bearer(jwtTestTokens.expiredAccess(liker.id)))
            .statusCode(200)
            .body("data.isLiked", equalTo(false))
            .body("data.likeCount", equalTo(1))
    }

    @Test
    fun `선택 인증에 좋아요한 회원의 리프레시 토큰을 보내면 비로그인으로 처리해 200과 isLiked=false다`() {
        val liker = createLiker()
        val feedId = createFeedLikedBy(liker)

        getFeedDetail(feedId, JwtTestTokens.bearer(jwtTestTokens.refresh(liker.id)))
            .statusCode(200)
            .body("data.isLiked", equalTo(false))
            .body("data.likeCount", equalTo(1))
    }

    @Test
    fun `선택 인증에 좋아요한 회원의 다른 secret 액세스 토큰을 보내면 비로그인으로 처리해 200과 isLiked=false다`() {
        val liker = createLiker()
        val feedId = createFeedLikedBy(liker)

        getFeedDetail(feedId, JwtTestTokens.bearer(jwtTestTokens.otherSecretAccess(liker.id)))
            .statusCode(200)
            .body("data.isLiked", equalTo(false))
            .body("data.likeCount", equalTo(1))
    }

    @Test
    fun `선택 인증에 탈퇴한 회원의 액세스 토큰을 보내면 비로그인으로 처리해 200과 isLiked=false다`() {
        val liker = createLiker()
        val feedId = createFeedLikedBy(liker)
        val authorization = getBearerToken(liker.id)
        withdraw(liker)

        getFeedDetail(feedId, authorization)
            .statusCode(200)
            .body("data.isLiked", equalTo(false))
            .body("data.likeCount", equalTo(0))
    }

    @Test
    fun `필수 인증에 탈퇴한 회원의 유효한 액세스 토큰을 보내면 401 AU201이다`() {
        val member = createAndSaveMember(memberId = "withdrawnme", email = "withdrawnme@example.com")
        val accessToken = jwtTestTokens.access(member.id)
        withdraw(member)

        assertThat(tokenProvider.isAccessToken(accessToken)).isTrue()
        getMyProfile(JwtTestTokens.bearer(accessToken))
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
    }

    @Test
    fun `필수 인증에 서버 키로 서명한 만료 액세스 토큰을 보내면 401 AU201이다`() {
        val member = createAndSaveMember(memberId = "expiredaccess", email = "expiredaccess@example.com")

        getMyProfile(JwtTestTokens.bearer(jwtTestTokens.expiredAccess(member.id)))
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
    }

    @Test
    fun `필수 인증에 소문자 bearer 접두사로 유효한 액세스 토큰을 보내면 401 AU201이다`() {
        val member = createAndSaveMember(memberId = "lowerbearer", email = "lowerbearer@example.com")

        getMyProfile("bearer ${jwtTestTokens.access(member.id)}")
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
    }

    @Test
    fun `필수 인증에 Bearer 접두사 없이 유효한 액세스 토큰만 보내면 401 AU201이다`() {
        val member = createAndSaveMember(memberId = "noprefix", email = "noprefix@example.com")

        getMyProfile(jwtTestTokens.access(member.id))
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
    }

    private fun createLiker(): MemberJpaEntity =
        createAndSaveMember(memberId = "feedliker", email = "feedliker@example.com", socialId = "feedliker")

    private fun createFeedLikedBy(liker: MemberJpaEntity): Long {
        val author = createAndSaveMember(memberId = "feedauthor", email = "feedauthor@example.com", socialId = "author")
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "선택 인증 피드", content = "선택 인증 피드 내용", board = createAndSaveBoard(), member = author)
        )
        likeFeedJpaRepository.save(LikeFeedJpaEntity(member = liker, feed = feed))
        return feed.id!!
    }

    private fun getFeedDetail(feedId: Long, authorization: String): ValidatableResponse =
        RestAssured.given()
            .header("Authorization", authorization)
            .`when`()
            .get("/api/v1/feeds/{feedId}", feedId)
            .then()

    private fun getMyProfile(authorization: String): ValidatableResponse =
        RestAssured.given()
            .header("Authorization", authorization)
            .`when`()
            .get("/api/v1/members/me")
            .then()
}
