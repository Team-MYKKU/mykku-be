package com.example.mykku.preference.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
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
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("취향 저장 배열의 null 원소 현재 동작 통합 테스트 - 토큰·정의되지 않은 값과의 우선순위와 500 C402 응답 바이트 (BUG-35)")
class PreferenceNullElementControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var member: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        member = createAndSaveMember()
    }

    @ParameterizedTest(name = "{displayName} [{0} · {1} · {2}]")
    @MethodSource("kindsInvalidTokensAndNullElementBodies")
    @DisplayName("현재 동작 - 무효한 토큰으로 [null]이나 [A, null]을 보내면 401 AU201이고 저장값은 그대로다(BUG-35)")
    fun `현재 동작 - 무효한 토큰의 null 원소 저장 요청은 AU201이고 저장값이 그대로다`(
        kind: PreferenceKind,
        token: RejectedAuthorization,
        body: NullElementBody
    ) {
        saveExisting(kind)

        val response = post(kind, token.of(jwtTestTokens, member.id), body.of(kind))

        ErrorResponseBytes.assertExact(response, AuthErrorCode.UNAUTHORIZED)
        assertThat(storedValues(kind)).containsExactly(kind.second)
    }

    @ParameterizedTest(name = "{displayName} [{0} · {1} · {2}]")
    @MethodSource("kindsSendersAndNullWithUndefinedBodies")
    @DisplayName("현재 동작 - null 원소와 정의되지 않은 값을 함께 보내면 유효한 토큰이든 토큰이 없든 400 C101이고 저장값은 그대로다(BUG-35)")
    fun `현재 동작 - null 원소와 정의되지 않은 값이 함께 있으면 C101이 먼저이고 저장값이 그대로다`(
        kind: PreferenceKind,
        sender: Sender,
        body: NullWithUndefinedBody
    ) {
        saveExisting(kind)

        val response = post(kind, authorizationOf(sender), body.of(kind))

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_INPUT)
        assertThat(storedValues(kind)).containsExactly(kind.second)
    }

    @ParameterizedTest(name = "{displayName} [{0} · {1}]")
    @MethodSource("kindsAndNullElementBodies")
    @DisplayName("현재 동작 - 유효한 토큰으로 [null]이나 [A, null]을 보내면 500 C402 응답 바이트이고 조회 결과는 저장값 그대로다(BUG-35)")
    fun `현재 동작 - 유효한 토큰의 null 원소 저장 요청은 C402이고 조회 결과가 그대로다`(
        kind: PreferenceKind,
        body: NullElementBody
    ) {
        saveExisting(kind)

        val response = post(kind, getBearerToken(member.id), body.of(kind))

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(readValues(kind)).containsExactly(kind.second)
    }

    private fun saveExisting(kind: PreferenceKind) {
        val body = """{"${kind.bodyField}":["${kind.second}"]}"""
        assertThat(post(kind, getBearerToken(member.id), body).statusCode).isEqualTo(200)
    }

    private fun post(kind: PreferenceKind, authorization: String?, body: String): Response {
        val spec = RestAssured.given().contentType(ContentType.JSON).body(body)
        authorization?.let { spec.header("Authorization", it) }
        return spec.`when`().post(kind.path)
    }

    private fun readValues(kind: PreferenceKind): List<String> {
        val response = RestAssured.given().headers(createAuthHeaders(member.id)).`when`().get(kind.path)
        assertThat(response.statusCode).isEqualTo(200)
        return response.path<List<String>>(kind.responsePath)
    }

    private fun authorizationOf(sender: Sender): String? =
        if (sender == Sender.VALID_TOKEN) getBearerToken(member.id) else null

    private fun storedValues(kind: PreferenceKind): List<String> =
        jdbcTemplate.queryForList(kind.storedValuesSql, String::class.java, member.id).requireNoNulls()

    enum class Sender { VALID_TOKEN, NO_TOKEN }

    enum class NullElementBody(val of: (PreferenceKind) -> String) {
        NULL_ONLY({ """{"${it.bodyField}":[null]}""" }),
        VALUE_AND_NULL({ """{"${it.bodyField}":["${it.first}",null]}""" })
    }

    enum class NullWithUndefinedBody(val of: (PreferenceKind) -> String) {
        NULL_THEN_UNDEFINED({ """{"${it.bodyField}":[null,"${it.first.lowercase()}"]}""" }),
        VALUE_NULL_UNDEFINED({ """{"${it.bodyField}":["${it.first}",null,"${it.first.lowercase()}"]}""" })
    }

    companion object {
        @JvmStatic
        fun kindsInvalidTokensAndNullElementBodies(): List<Arguments> =
            ArgumentGrid.of(PreferenceKind.entries, RejectedAuthorization.INVALID_TOKENS, NullElementBody.entries)

        @JvmStatic
        fun kindsSendersAndNullWithUndefinedBodies(): List<Arguments> =
            ArgumentGrid.of(PreferenceKind.entries, Sender.entries, NullWithUndefinedBody.entries)

        @JvmStatic
        fun kindsAndNullElementBodies(): List<Arguments> =
            ArgumentGrid.of(PreferenceKind.entries, NullElementBody.entries)
    }
}
