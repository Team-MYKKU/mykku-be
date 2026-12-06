package com.example.mykku.preference.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.ArgumentGrid
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.RejectedAuthorization
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("취향 저장의 토큰·본문 오류 우선순위 현재 동작 통합 테스트 (MAINT-53)")
class PreferenceErrorPrecedenceControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var member: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        member = createAndSaveMember()
    }

    @ParameterizedTest(name = "{displayName} [{0} · {1} · {2}]")
    @MethodSource("kindsInvalidTokensAndMalformedBodies")
    @DisplayName("현재 동작 - 무효한 토큰으로 정의되지 않은 값·깨진 JSON·필드 누락·null·빈 본문을 보내면 401이 아니라 400 C101이고 저장값은 그대로다(MAINT-53)")
    fun `현재 동작 - 무효한 토큰의 잘못된 본문은 AU201보다 C101이 먼저다`(
        kind: PreferenceKind,
        token: RejectedAuthorization,
        body: MalformedBody
    ) {
        saveExisting(kind)

        val response = post(kind, token.of(jwtTestTokens, member.id), ContentType.JSON, body.of(kind))

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_INPUT)
        assertThat(storedValues(kind)).containsExactly(kind.first)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("현재 동작 - 토큰 없이 Content-Type text/plain으로 보내면 401이 아니라 415 C203이고 저장값은 그대로다(MAINT-53)")
    fun `현재 동작 - 토큰 없는 JSON 아닌 본문은 AU201보다 C203이 먼저다`(kind: PreferenceKind) {
        saveExisting(kind)

        val response = post(kind, null, ContentType.TEXT, "${kind.bodyField}=${kind.second}")

        ErrorResponseBytes.assertExact(response, CommonErrorCode.UNSUPPORTED_MEDIA_TYPE)
        assertThat(storedValues(kind)).containsExactly(kind.first)
    }

    private fun saveExisting(kind: PreferenceKind) {
        val body = """{"${kind.bodyField}":["${kind.first}"]}"""
        assertThat(post(kind, getBearerToken(member.id), ContentType.JSON, body).statusCode).isEqualTo(200)
    }

    private fun post(kind: PreferenceKind, authorization: String?, contentType: ContentType, body: String): Response {
        val spec = RestAssured.given().contentType(contentType).body(body)
        authorization?.let { spec.header("Authorization", it) }
        return spec.`when`().post(kind.path)
    }

    private fun storedValues(kind: PreferenceKind): List<String> =
        jdbcTemplate.queryForList(kind.storedValuesSql, String::class.java, member.id).requireNoNulls()

    enum class MalformedBody(val of: (PreferenceKind) -> String) {
        UNDEFINED_VALUE({ """{"${it.bodyField}":["${it.first.lowercase()}"]}""" }),
        BROKEN_JSON({ "{" }),
        MISSING_FIELD({ "{}" }),
        NULL_FIELD({ """{"${it.bodyField}":null}""" }),
        EMPTY_BODY({ "" })
    }

    companion object {
        @JvmStatic
        fun kindsInvalidTokensAndMalformedBodies(): List<Arguments> =
            ArgumentGrid.of(PreferenceKind.entries, RejectedAuthorization.INVALID_TOKENS, MalformedBody.entries)
    }
}
