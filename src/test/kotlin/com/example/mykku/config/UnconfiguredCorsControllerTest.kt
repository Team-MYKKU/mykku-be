package com.example.mykku.config

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders

@DisplayName("CORS 설정이 없는 서버의 CORS 요청 응답 통합 테스트")
class UnconfiguredCorsControllerTest : BaseControllerTest() {

    @Test
    fun `다른 출처의 preflight 요청은 403과 Invalid CORS request로 거절하고 Vary 헤더 세 개를 붙인다`() {
        val response = preflight("/api/v1/feeds")

        assertRejected(response)
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isNull()
        assertThat(response.header(REQUEST_ID)).matches(GENERATED_REQUEST_ID)
        assertThat(response.header(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isNull()
    }

    @Test
    fun `없는 경로의 preflight 요청도 403으로 거절하고 Vary 헤더 세 개를 붙인다`() {
        assertRejected(preflight("/api/v1/not-exist"))
    }

    @Test
    fun `없는 경로로 온 해석할 수 없는 Origin 요청은 403으로 거절한다`() {
        val response = RestAssured.given()
            .header(HttpHeaders.ORIGIN, MALFORMED_ORIGIN)
            .`when`()
            .get("/api/v1/not-exist")

        assertRejected(response)
    }

    @Test
    fun `다른 출처의 일반 요청은 CORS 헤더 없이 처리한다`() {
        val response = RestAssured.given()
            .header(HttpHeaders.ORIGIN, OTHER_ORIGIN)
            .`when`()
            .get("/api/error-codes/domains")

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.header(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isNull()
        assertThat(response.headers.getValues(HttpHeaders.VARY)).isEmpty()
    }

    private fun assertRejected(response: Response) {
        assertThat(response.statusCode).isEqualTo(403)
        assertThat(response.body.asString()).isEqualTo("Invalid CORS request")
        assertThat(response.headers.getValues(HttpHeaders.VARY)).containsExactly(*VARY_VALUES)
    }

    private fun preflight(path: String): Response = RestAssured.given()
        .header(HttpHeaders.ORIGIN, OTHER_ORIGIN)
        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
        .`when`()
        .options(path)

    private companion object {
        const val OTHER_ORIGIN = "https://other.example"
        const val MALFORMED_ORIGIN = "http://localhost:abc"
        const val REQUEST_ID = "X-Request-ID"
        const val GENERATED_REQUEST_ID = "^[0-9a-f]{8}$"
        val VARY_VALUES = arrayOf(
            HttpHeaders.ORIGIN,
            HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
            HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS
        )
    }
}
