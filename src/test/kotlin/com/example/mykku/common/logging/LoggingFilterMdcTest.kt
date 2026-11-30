package com.example.mykku.common.logging

import com.example.mykku.common.logging.RequestLogContext.REQUEST_ID_HEADER
import com.example.mykku.common.logging.RequestLogContext.REQUEST_ID_KEY
import com.example.mykku.common.logging.RequestLogContext.TRACE_ID_KEY
import jakarta.servlet.FilterChain
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.slf4j.MDC
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse

@DisplayName("LoggingFilter MDC - 로그 표시용 요청 ID와 응답에 내보내지 않는 서버 전용 trace-id")
class LoggingFilterMdcTest {

    private val filter = LoggingFilter()

    @AfterEach
    fun clearMdc() {
        MDC.clear()
    }

    @Test
    fun `헤더가 없으면 trace-id는 전체 UUID이고 생성한 요청 ID는 같은 UUID의 앞 8자리다`() {
        val result = filterCapturingMdc(request(null))

        val traceId = result.mdc.getValue(TRACE_ID_KEY)
        assertThat(traceId).matches(UUID_PATTERN)
        assertThat(result.response.getHeader(REQUEST_ID_HEADER)).isEqualTo(traceId.substring(0, 8))
        assertThat(result.mdc).containsEntry(REQUEST_ID_KEY, traceId.substring(0, 8))
    }

    @Test
    fun `요청 ID를 보내도 요청마다 새 trace-id를 만든다`() {
        val first = filterCapturingMdc(request("abc-123")).mdc
        val second = filterCapturingMdc(request("abc-123")).mdc

        assertThat(listOf(first, second)).allSatisfy { assertThat(it.getValue(TRACE_ID_KEY)).matches(UUID_PATTERN) }
        assertThat(first.getValue(TRACE_ID_KEY)).isNotEqualTo(second.getValue(TRACE_ID_KEY))
    }

    @ParameterizedTest(name = "[{0}] -> MDC [{1}]")
    @CsvSource(
        "abc-123, abc-123",
        "'a b/c', a_b_c",
        "'abc def', abc_def",
        "'', -",
        "'[x|y]', _x_y_"
    )
    fun `보낸 요청 ID는 응답 헤더에 원본 그대로, MDC에는 표시용 정규화 값으로 둔다`(sent: String, display: String) {
        val result = filterCapturingMdc(request(sent))

        assertThat(result.response.getHeader(REQUEST_ID_HEADER)).isEqualTo(sent)
        assertThat(result.mdc).containsEntry(REQUEST_ID_KEY, display)
    }

    @Test
    fun `긴 요청 ID는 응답 헤더에 원본 그대로, MDC에는 64자로 자른 값으로 둔다`() {
        val sent = "r".repeat(100)

        val result = filterCapturingMdc(request(sent))

        assertThat(result.response.getHeader(REQUEST_ID_HEADER)).isEqualTo(sent)
        assertThat(result.mdc).containsEntry(REQUEST_ID_KEY, "r".repeat(64))
    }

    @Test
    fun `trace-id는 응답 헤더 이름·값 어디에도 내보내지 않는다`() {
        val result = filterCapturingMdc(request(null))

        val traceId = result.mdc.getValue(TRACE_ID_KEY)
        assertThat(result.response.headerNames).containsExactly(REQUEST_ID_HEADER)
        assertThat(result.response.getHeaders(REQUEST_ID_HEADER)).doesNotContain(traceId)
    }

    @Test
    fun `체인 안의 MDC에는 요청 ID와 trace-id 두 키만 있고 요청이 끝나면 모두 비운다`() {
        val result = filterCapturingMdc(request("abc-123"))

        assertThat(result.mdc.keys).containsExactlyInAnyOrder(REQUEST_ID_KEY, TRACE_ID_KEY)
        assertThat(MDC.getCopyOfContextMap().orEmpty()).isEmpty()
    }

    private fun filterCapturingMdc(request: MockHttpServletRequest): FilterResult {
        var captured: Map<String, String> = emptyMap()
        val chain = FilterChain { _, _ -> captured = MDC.getCopyOfContextMap().orEmpty() }
        val response = MockHttpServletResponse()

        filter.doFilter(request, response, chain)

        return FilterResult(response, captured)
    }

    private fun request(requestId: String?): MockHttpServletRequest {
        val request = MockHttpServletRequest("GET", "/api/v1/boards")
        requestId?.let { request.addHeader(REQUEST_ID_HEADER, it) }
        return request
    }

    private class FilterResult(val response: MockHttpServletResponse, val mdc: Map<String, String>)

    private companion object {
        const val UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}"
    }
}
