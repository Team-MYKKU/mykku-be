package com.example.mykku.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.web.cors.CorsConfiguration

@DisplayName("CORS 설정이 없는 요청의 CORS 처리 단위 테스트")
class UnconfiguredCorsProcessorTest {

    private val processor = UnconfiguredCorsProcessor()

    private val response = MockHttpServletResponse()

    @Test
    fun `CORS 요청이 아니면 통과시키고 Vary 헤더 세 개를 붙인다`() {
        val passed = processor.processRequest(null, request("GET", origin = null), response)

        assertThat(passed).isTrue()
        assertThat(response.status).isEqualTo(200)
        assertThat(response.getHeaders(HttpHeaders.VARY)).containsExactly(*VARY_VALUES)
    }

    @Test
    fun `이미 있는 Vary 값은 다시 붙이지 않는다`() {
        response.addHeader(HttpHeaders.VARY, HttpHeaders.ORIGIN)

        processor.processRequest(null, request("GET", origin = null), response)

        assertThat(response.getHeaders(HttpHeaders.VARY)).containsExactly(*VARY_VALUES)
    }

    @Test
    fun `다른 출처의 preflight 요청은 403과 Invalid CORS request로 거절한다`() {
        val preflight = request("OPTIONS", OTHER_ORIGIN).apply {
            addHeader(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
        }

        val passed = processor.processRequest(null, preflight, response)

        assertThat(passed).isFalse()
        assertThat(response.status).isEqualTo(403)
        assertThat(response.contentAsString).isEqualTo("Invalid CORS request")
        assertThat(response.getHeaders(HttpHeaders.VARY)).containsExactly(*VARY_VALUES)
    }

    @Test
    fun `다른 출처의 일반 요청은 CORS 헤더 없이 통과시킨다`() {
        val passed = processor.processRequest(null, request("GET", OTHER_ORIGIN), response)

        assertThat(passed).isTrue()
        assertThat(response.status).isEqualTo(200)
        assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isNull()
    }

    @Test
    fun `해석할 수 없는 Origin은 403으로 거절한다`() {
        val passed = processor.processRequest(null, request("GET", "http://localhost:abc"), response)

        assertThat(passed).isFalse()
        assertThat(response.status).isEqualTo(403)
        assertThat(response.contentAsString).isEqualTo("Invalid CORS request")
    }

    @Test
    fun `응답에 이미 Access-Control-Allow-Origin이 있으면 preflight여도 통과시킨다`() {
        response.addHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, OTHER_ORIGIN)
        val preflight = request("OPTIONS", OTHER_ORIGIN).apply {
            addHeader(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
        }

        val passed = processor.processRequest(null, preflight, response)

        assertThat(passed).isTrue()
        assertThat(response.status).isEqualTo(200)
        assertThat(response.getHeaders(HttpHeaders.VARY)).containsExactly(*VARY_VALUES)
    }

    @Test
    fun `CORS 설정이 있으면 Spring 기본 처리에 맡긴다`() {
        val config = CorsConfiguration().apply { addAllowedOrigin(OTHER_ORIGIN) }

        val passed = processor.processRequest(config, request("GET", OTHER_ORIGIN), response)

        assertThat(passed).isTrue()
        assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isEqualTo(OTHER_ORIGIN)
    }

    private fun request(method: String, origin: String?): MockHttpServletRequest =
        MockHttpServletRequest(method, "/api/v1/feeds").apply {
            origin?.let { addHeader(HttpHeaders.ORIGIN, it) }
        }

    private companion object {
        const val OTHER_ORIGIN = "https://other.example"
        val VARY_VALUES = arrayOf(
            HttpHeaders.ORIGIN,
            HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
            HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS
        )
    }
}
