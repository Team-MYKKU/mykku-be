package com.example.mykku.common.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.response.Response
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

@DisplayName(
    "내 활동 목록(콘테스트·이벤트·피드)의 page·size 오류 우선순위 - 형식 오류 C106이 값 검사보다, " +
        "page 검사 C103이 size 검사 C104보다 먼저이고, 토큰이 없으면 값이 틀려도 401 AU201이다 (READ-13 기준)"
)
class MyActivityPagePrecedenceControllerTest : BaseControllerTest() {

    @ParameterizedTest(name = "{0}?{1} -> {2}")
    @MethodSource("signedInCases")
    fun `로그인 요청은 형식 오류를 값 검사보다, page 검사를 size 검사보다 먼저 한다`(
        path: String,
        query: String,
        expected: DomainErrorCode
    ) {
        val member = createAndSaveMember()
        val response = request(path, query, createAuthHeaders(member.id))

        ErrorResponseBytes.assertExact(response, expected)
    }

    @ParameterizedTest(name = "{0}?{1}")
    @MethodSource("anonymousCases")
    fun `토큰이 없으면 page·size 값이 틀려도 값 검사보다 먼저 401 AU201이다`(path: String, query: String) {
        val response = request(path, query, emptyMap())

        ErrorResponseBytes.assertExact(response, AuthErrorCode.UNAUTHORIZED)
    }

    private fun request(path: String, query: String, headers: Map<String, String>): Response =
        RestAssured.given()
            .headers(headers)
            .urlEncodingEnabled(false)
            .`when`()
            .get("$path?$query")

    companion object {
        private val PATHS = listOf(
            "/api/v1/members/me/contests",
            "/api/v1/members/me/events",
            "/api/v1/members/me/feeds"
        )
        private val SIGNED_IN = listOf(
            "page=-1&size=0" to CommonErrorCode.INVALID_PAGE_NUMBER,
            "page=-1&size=1001" to CommonErrorCode.INVALID_PAGE_NUMBER,
            "page=abc&size=0" to CommonErrorCode.INVALID_PARAMETER_TYPE,
            "page=-1&size=abc" to CommonErrorCode.INVALID_PARAMETER_TYPE
        )
        private val ANONYMOUS = listOf("page=-1", "size=0", "size=1001", "page=-1&size=0")

        @JvmStatic
        fun signedInCases(): List<Arguments> =
            PATHS.flatMap { path -> SIGNED_IN.map { (query, error) -> Arguments.of(path, query, error) } }

        @JvmStatic
        fun anonymousCases(): List<Arguments> =
            PATHS.flatMap { path -> ANONYMOUS.map { query -> Arguments.of(path, query) } }
    }
}
