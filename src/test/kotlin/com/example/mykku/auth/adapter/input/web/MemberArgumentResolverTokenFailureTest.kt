package com.example.mykku.auth.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeFeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.HibernateStatisticsDelta
import com.example.mykku.util.JwtTestTokens
import io.restassured.RestAssured
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("@CurrentMember 리졸버 - 토큰이 쓸 수 없으면 회원을 조회하지 않고 필수는 401 AU201, 선택은 비로그인이다 (ARCH-06 기준)")
class MemberArgumentResolverTokenFailureTest : BaseControllerTest() {

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var likeFeedJpaRepository: LikeFeedJpaRepository

    private val statistics by lazy { HibernateStatisticsDelta(entityManagerFactory) }

    @ParameterizedTest(name = "{0}")
    @EnumSource(TokenCase::class)
    @DisplayName("필수 인증 - 401 AU201이고 SQL이 0번이며 DB 커넥션도 얻지 않는다")
    fun `필수 인증은 401 AU201이고 SQL이 0번이며 DB 커넥션도 얻지 않는다`(case: TokenCase) {
        val member = createAndSaveMember(memberId = "requiredfail", email = "requiredfail@example.com")
        val authorization = case.authorization(jwtTestTokens, member.id)

        lateinit var response: ExtractableResponse<Response>
        var statements = 0L
        // 커넥션을 얻으면 DB 장애나 풀 고갈 때 401이 아니라 500이 된다. 트랜잭션만 열어도 여기서 잡힌다
        val connections = statistics.connections {
            statements = statistics.statements { response = get("/api/v1/members/me", authorization) }
        }

        assertThat(response.statusCode()).isEqualTo(401)
        assertThat(response.path<String>("code")).isEqualTo(AuthErrorCode.UNAUTHORIZED.code)
        assertThat(statements).isZero()
        assertThat(connections).isZero()
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(TokenCase::class)
    @DisplayName("선택 인증 - 200 비로그인 응답이고 SQL 수가 헤더 없는 요청과 같다")
    fun `선택 인증은 비로그인으로 처리하고 SQL 수가 헤더 없는 요청과 같다`(case: TokenCase) {
        val liker =
            createAndSaveMember(memberId = "optionalfail", email = "optionalfail@example.com", socialId = "liker")
        val path = "/api/v1/feeds/${createFeedLikedBy(liker)}"
        val anonymousStatements = statistics.statements { get(path, null) }
        val authorization = case.authorization(jwtTestTokens, liker.id)

        lateinit var response: ExtractableResponse<Response>
        val statements = statistics.statements { response = get(path, authorization) }

        assertThat(response.statusCode()).isEqualTo(200)
        assertThat(response.path<Boolean>("data.isLiked")).isFalse()
        assertThat(response.path<Int>("data.likeCount")).isEqualTo(1)
        assertThat(statements).isEqualTo(anonymousStatements)
    }

    private fun createFeedLikedBy(liker: MemberJpaEntity): Long {
        val author = createAndSaveMember(memberId = "failauthor", email = "failauthor@example.com", socialId = "author")
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "토큰 실패 피드", content = "토큰 실패 피드 내용", board = createAndSaveBoard(), member = author)
        )
        likeFeedJpaRepository.save(LikeFeedJpaEntity(member = liker, feed = feed))
        return feed.id!!
    }

    private fun get(path: String, authorization: String?): ExtractableResponse<Response> =
        RestAssured.given()
            .apply { if (authorization != null) header("Authorization", authorization) }
            .`when`()
            .get(path)
            .then()
            .extract()

    enum class TokenCase(private val label: String, val authorization: (JwtTestTokens, Long) -> String?) {
        NO_HEADER("Authorization 헤더 없음", { _, _ -> null }),
        NOT_BEARER("Bearer가 아닌 접두사", { tokens, pk -> "Basic ${tokens.access(pk)}" }),
        MALFORMED("JWT 형식이 아닌 토큰", { _, _ -> JwtTestTokens.bearer("not-a-jwt") }),
        OTHER_SECRET("다른 키로 서명한 액세스 토큰", { tokens, pk -> JwtTestTokens.bearer(tokens.otherSecretAccess(pk)) }),
        EXPIRED("만료된 액세스 토큰", { tokens, pk -> JwtTestTokens.bearer(tokens.expiredAccess(pk)) }),
        REFRESH("리프레시 토큰", { tokens, pk -> JwtTestTokens.bearer(tokens.refresh(pk)) });

        override fun toString(): String = label
    }
}
