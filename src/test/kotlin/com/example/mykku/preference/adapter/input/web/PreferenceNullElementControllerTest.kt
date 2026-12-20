package com.example.mykku.preference.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.common.exception.BaseExceptionHandler
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.preference.adapter.input.web.PreferenceRequestGuardControllerTest.NullElementBody
import com.example.mykku.util.ArgumentGrid
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.LogCapture
import com.example.mykku.util.RejectedAuthorization
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("취향 저장 배열의 null 원소 통합 테스트 - 토큰·정의되지 않은 값·409와의 우선순위와 400 C101 응답 바이트 (BUG-35)")
class PreferenceNullElementControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var member: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        member = createAndSaveMember()
    }

    @ParameterizedTest(name = "{displayName} [{0} · {1} · {2}]")
    @MethodSource("kindsRejectedTokensAndNullElementBodies")
    @DisplayName("현재 동작 - 토큰 없이 또는 무효한 토큰으로 [null]이나 [A, null]을 보내면 401 AU201 바이트이고 저장값은 그대로다(BUG-35)")
    fun `현재 동작 - 토큰이 없거나 무효한 null 원소 저장 요청은 AU201이고 저장값이 그대로다`(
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
    @DisplayName("유효한 토큰으로 [null]이나 [A, null]을 보내면 정의되지 않은 값과 같은 400 C101 바이트이고 조회 결과는 저장값 그대로다(BUG-35)")
    fun `유효한 토큰의 null 원소 저장 요청은 C101이고 조회 결과가 그대로다`(
        kind: PreferenceKind,
        body: NullElementBody
    ) {
        saveExisting(kind)

        val response = post(kind, getBearerToken(member.id), body.of(kind))

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_INPUT)
        assertThat(readValues(kind)).containsExactly(kind.second)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("저장된 값이나 중복 값과 null 원소를 함께 보내도 409 C302보다 먼저 400 C101이고 저장값은 그대로다(BUG-35)")
    fun `null 원소는 저장된 값·중복 값의 409보다 먼저 C101이다`(kind: PreferenceKind) {
        saveExisting(kind)
        val withStored = """{"${kind.bodyField}":["${kind.second}",null]}"""
        val withDuplicate = """{"${kind.bodyField}":["${kind.first}","${kind.first}",null]}"""

        listOf(withStored, withDuplicate).forEach { body ->
            ErrorResponseBytes.assertExact(post(kind, getBearerToken(member.id), body), CommonErrorCode.INVALID_INPUT)
        }
        assertThat(storedValues(kind)).containsExactly(kind.second)
    }

    @Test
    fun `null 원소 거절은 이유만 담은 WARN 한 줄을 남긴다`() {
        val body = """{"${PreferenceKind.GENRE.bodyField}":["${PreferenceKind.GENRE.first}",null]}"""

        val warnings = LogCapture(BaseExceptionHandler::class.java).use { logs ->
            val response = post(PreferenceKind.GENRE, getBearerToken(member.id), body)
            ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_INPUT)
            logs.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly("CommonException[C101]: 배열에 null 원소가 있습니다")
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

    enum class NullWithUndefinedBody(val of: (PreferenceKind) -> String) {
        NULL_THEN_UNDEFINED({ """{"${it.bodyField}":[null,"${it.first.lowercase()}"]}""" }),
        VALUE_NULL_UNDEFINED({ """{"${it.bodyField}":["${it.first}",null,"${it.first.lowercase()}"]}""" })
    }

    companion object {
        @JvmStatic
        fun kindsRejectedTokensAndNullElementBodies(): List<Arguments> =
            ArgumentGrid.of(PreferenceKind.entries, RejectedAuthorization.entries, NullElementBody.entries)

        @JvmStatic
        fun kindsSendersAndNullWithUndefinedBodies(): List<Arguments> =
            ArgumentGrid.of(PreferenceKind.entries, Sender.entries, NullWithUndefinedBody.entries)

        @JvmStatic
        fun kindsAndNullElementBodies(): List<Arguments> =
            ArgumentGrid.of(PreferenceKind.entries, NullElementBody.entries)
    }
}
