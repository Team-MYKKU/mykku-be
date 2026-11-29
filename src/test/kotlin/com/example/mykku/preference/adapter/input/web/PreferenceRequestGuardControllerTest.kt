package com.example.mykku.preference.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.JwtTestTokens
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("취향 API의 인증·요청 본문 검증 통합 테스트")
class PreferenceRequestGuardControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var member: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        member = createAndSaveMember()
    }

    @ParameterizedTest(name = "{displayName} [{0} · {1}]")
    @MethodSource("kindsAndSaveTokens")
    @DisplayName("취향 저장 - 토큰이 없거나 서명 오류·만료·리프레시·Bearer 없는 토큰이면 401 AU201이고 저장값은 그대로다")
    fun `저장 요청의 토큰이 없거나 무효하면 AU201이고 저장값이 그대로다`(kind: PreferenceKind, token: TokenCase) {
        saveExisting(kind)

        given(authorization(token)).contentType(ContentType.JSON).body(kind.body(kind.second))
            .`when`().post(kind.path)
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
        assertThat(storedValues(kind)).containsExactly(kind.first)
    }

    @ParameterizedTest(name = "{displayName} [{0} · {1}]")
    @MethodSource("kindsAndNullElementBodies")
    @DisplayName("취향 저장 - [A]가 저장된 상태에서 토큰 없이 [null]이나 [A, null]을 보내면 401 AU201이고 DB 저장값은 [A] 그대로다")
    fun `토큰 없는 null 원소 저장 요청은 AU201이고 저장값이 그대로다`(kind: PreferenceKind, body: NullElementBody) {
        saveExisting(kind)

        postRaw(kind, null, body.of(kind))
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
        assertThat(storedValues(kind)).containsExactly(kind.first)
    }

    @ParameterizedTest(name = "{displayName} [{0} · {1}]")
    @MethodSource("kindsAndReadTokens")
    @DisplayName("취향 조회 - 서명 오류·만료·Bearer 없는 토큰이면 401 AU201이다")
    fun `조회 요청의 토큰이 무효하면 AU201이다`(kind: PreferenceKind, token: TokenCase) {
        given(authorization(token))
            .`when`().get(kind.path)
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
    }

    @ParameterizedTest(name = "{displayName} [{0} · {1}]")
    @MethodSource("kindsAndBadBodies")
    @DisplayName("취향 저장 - 유효한 토큰으로 정의되지 않은 값·필드 누락·null·깨진 JSON·빈 본문을 보내면 400 C101이고 저장값은 그대로다")
    fun `잘못된 본문은 C101이고 저장값이 그대로다`(kind: PreferenceKind, body: BadBody) {
        saveExisting(kind)

        postRaw(kind, getBearerToken(member.id), body.of(kind))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
            .body("message", equalTo(CommonErrorCode.INVALID_INPUT.message))
        assertThat(storedValues(kind)).containsExactly(kind.first)
    }

    @ParameterizedTest(name = "{displayName} [{0} · {1}]")
    @MethodSource("kindsAndBadBodiesWithoutBrokenJson")
    @DisplayName("현재 동작 - 토큰 없이 정의되지 않은 값·필드 누락·null·빈 본문을 보내면 401이 아니라 400 C101이다(MAINT-53)")
    fun `현재 동작 - 토큰 없는 잘못된 본문은 AU201보다 C101이 먼저다`(kind: PreferenceKind, body: BadBody) {
        postRaw(kind, null, body.of(kind))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
    }

    private fun saveExisting(kind: PreferenceKind) {
        postRaw(kind, getBearerToken(member.id), """{"${kind.bodyField}":["${kind.first}"]}""").statusCode(200)
    }

    private fun postRaw(kind: PreferenceKind, authorization: String?, body: String): ValidatableResponse =
        given(authorization).contentType(ContentType.JSON).body(body)
            .`when`().post(kind.path)
            .then()

    private fun given(authorization: String?): RequestSpecification {
        val spec = RestAssured.given()
        return authorization?.let { spec.header("Authorization", it) } ?: spec
    }

    private fun authorization(token: TokenCase): String? = when (token) {
        TokenCase.NONE -> null
        TokenCase.OTHER_SECRET -> JwtTestTokens.bearer(jwtTestTokens.otherSecretAccess(member.id))
        TokenCase.EXPIRED -> JwtTestTokens.bearer(jwtTestTokens.expiredAccess(member.id))
        TokenCase.REFRESH -> JwtTestTokens.bearer(jwtTestTokens.refresh(member.id))
        TokenCase.NO_BEARER_PREFIX -> jwtTestTokens.access(member.id)
    }

    private fun storedValues(kind: PreferenceKind): List<String> =
        jdbcTemplate.queryForList(kind.storedValuesSql, String::class.java, member.id).requireNoNulls()

    enum class TokenCase { NONE, OTHER_SECRET, EXPIRED, REFRESH, NO_BEARER_PREFIX }

    enum class BadBody(val of: (PreferenceKind) -> String) {
        LOWERCASE_VALUE({ """{"${it.bodyField}":["${it.first.lowercase()}"]}""" }),
        MISSING_FIELD({ "{}" }),
        NULL_FIELD({ """{"${it.bodyField}":null}""" }),
        BROKEN_JSON({ "{" }),
        EMPTY_BODY({ "" })
    }

    enum class NullElementBody(val of: (PreferenceKind) -> String) {
        NULL_ONLY({ """{"${it.bodyField}":[null]}""" }),
        VALUE_AND_NULL({ """{"${it.bodyField}":["${it.first}",null]}""" })
    }

    companion object {
        @JvmStatic
        fun kindsAndSaveTokens(): List<Arguments> = combine(TokenCase.entries)

        @JvmStatic
        fun kindsAndNullElementBodies(): List<Arguments> = combine(NullElementBody.entries)

        @JvmStatic
        fun kindsAndReadTokens(): List<Arguments> =
            combine(listOf(TokenCase.OTHER_SECRET, TokenCase.EXPIRED, TokenCase.NO_BEARER_PREFIX))

        @JvmStatic
        fun kindsAndBadBodies(): List<Arguments> = combine(BadBody.entries)

        @JvmStatic
        fun kindsAndBadBodiesWithoutBrokenJson(): List<Arguments> = combine(BadBody.entries - BadBody.BROKEN_JSON)

        private fun combine(cases: List<Any>): List<Arguments> =
            PreferenceKind.entries.flatMap { kind -> cases.map { Arguments.of(kind, it) } }
    }
}
