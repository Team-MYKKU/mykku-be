package com.example.mykku.common.logging

import jakarta.servlet.DispatcherType
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletResponse
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Named
import org.junit.jupiter.api.Named.named
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.slf4j.MDC
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.web.util.WebUtils

@DisplayName("LoggingFilter 바깥 동작 고정 - X-Request-ID 채택·생성, 체인 전 헤더 설정, MDC 정리, 디스패치 범위")
class LoggingFilterTest {

    private val filter = LoggingFilter()

    @AfterEach
    fun clearMdc() {
        MDC.clear()
    }

    @Test
    fun `요청 헤더가 없으면 8자리 소문자 16진수 요청 ID를 만들어 응답 헤더에 쓴다`() {
        val response = filter(request(null))

        assertThat(response.getHeader(REQUEST_ID_HEADER)).matches(GENERATED_REQUEST_ID)
        assertThat(response.getHeaders(REQUEST_ID_HEADER)).hasSize(1)
    }

    @Test
    fun `요청 헤더가 없을 때 만드는 요청 ID는 요청마다 다르다`() {
        val generated = List(GENERATED_SAMPLES) { filter(request(null)).getHeader(REQUEST_ID_HEADER) }

        assertThat(generated).doesNotHaveDuplicates().allSatisfy { assertThat(it).matches(GENERATED_REQUEST_ID) }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("sentRequestIds")
    fun `요청 헤더가 있으면 빈 값·긴 값·특수문자도 검증 없이 원본 그대로 응답 헤더에 쓴다`(sent: String) {
        val response = filter(request(sent))

        assertThat(response.getHeader(REQUEST_ID_HEADER)).isEqualTo(sent)
        assertThat(response.getHeaders(REQUEST_ID_HEADER)).hasSize(1)
    }

    @Test
    fun `요청 헤더가 여러 개면 첫 값을 쓴다`() {
        val request = request("first-id").apply { addHeader(REQUEST_ID_HEADER, "second-id") }

        assertThat(filter(request).getHeader(REQUEST_ID_HEADER)).isEqualTo("first-id")
    }

    @Test
    fun `응답 헤더는 다음 필터 체인을 부르기 전에 설정한다`() {
        var seenByChain: String? = null
        val chain = FilterChain { _, response ->
            seenByChain = (response as HttpServletResponse).getHeader(REQUEST_ID_HEADER)
        }

        filter.doFilter(request("abc-123"), MockHttpServletResponse(), chain)

        assertThat(seenByChain).isEqualTo("abc-123")
    }

    @Test
    fun `요청이 끝나면 필터 전에 있던 값까지 MDC를 모두 비운다`() {
        MDC.put(OTHER_MDC_KEY, "value")

        filter(request("abc-123"))

        assertThat(MDC.getCopyOfContextMap().orEmpty()).isEmpty()
    }

    @Test
    fun `체인이 예외를 던져도 MDC를 모두 비우고 예외를 그대로 던진다`() {
        val failure = IllegalStateException("boom")

        assertThatThrownBy { filter.doFilter(request(null), MockHttpServletResponse()) { _, _ -> throw failure } }
            .isSameAs(failure)
        assertThat(MDC.getCopyOfContextMap().orEmpty()).isEmpty()
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("skippedDispatches")
    fun `ERROR·ASYNC 디스패치는 건너뛰어 응답 헤더를 쓰지 않고 MDC도 건드리지 않는다`(request: MockHttpServletRequest) {
        MDC.put(OTHER_MDC_KEY, "value")
        val chain = MockFilterChain()
        val response = MockHttpServletResponse()

        filter.doFilter(request, response, chain)

        assertThat(chain.request).isSameAs(request)
        assertThat(response.getHeader(REQUEST_ID_HEADER)).isNull()
        assertThat(MDC.getCopyOfContextMap()).isEqualTo(mapOf(OTHER_MDC_KEY to "value"))
    }

    private fun filter(request: MockHttpServletRequest): MockHttpServletResponse {
        return MockHttpServletResponse().also { filter.doFilter(request, it, MockFilterChain()) }
    }

    companion object {
        private const val REQUEST_ID_HEADER = "X-Request-ID"
        private const val GENERATED_REQUEST_ID = "[0-9a-f]{8}"
        private const val GENERATED_SAMPLES = 50
        private const val OTHER_MDC_KEY = "outer-key"

        private fun request(requestId: String?): MockHttpServletRequest {
            val request = MockHttpServletRequest("GET", "/api/v1/boards")
            requestId?.let { request.addHeader(REQUEST_ID_HEADER, it) }
            return request
        }

        @JvmStatic
        fun sentRequestIds(): List<Named<String>> = listOf(
            named("abc-123", "abc-123"),
            named("빈 값", ""),
            named("공백만", " "),
            named("ASCII 100자", "r".repeat(100)),
            named("공백 포함 'abc def'", "abc def"),
            named("공백·슬래시 포함 'a b/c'", "a b/c"),
            named("허용 문자 65자", "req-" + "9".repeat(61)),
            named("UUID", "3f2504e0-4f89-41d3-9a0c-0305e82c3301"),
            named("8자리 대문자 16진수", "0A1B2C3D"),
            named("한글", "요청-아이디")
        )

        @JvmStatic
        fun skippedDispatches(): List<Named<MockHttpServletRequest>> = listOf(
            named("ERROR", errorDispatch()),
            named("ASYNC", request(null).apply { dispatcherType = DispatcherType.ASYNC })
        )

        private fun errorDispatch(): MockHttpServletRequest = request(null).apply {
            dispatcherType = DispatcherType.ERROR
            setAttribute(WebUtils.ERROR_REQUEST_URI_ATTRIBUTE, "/api/v1/boards")
        }
    }
}
