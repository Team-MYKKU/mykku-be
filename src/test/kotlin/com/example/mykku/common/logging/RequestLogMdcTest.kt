package com.example.mykku.common.logging

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.spi.ILoggingEvent
import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.BaseExceptionHandler
import com.example.mykku.common.logging.RequestLogContext.REQUEST_ID_HEADER
import com.example.mykku.common.logging.RequestLogContext.REQUEST_ID_KEY
import com.example.mykku.common.logging.RequestLogContext.TRACE_ID_KEY
import com.example.mykku.config.LoggingInterceptor
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Duration

@DisplayName("요청 로그 MDC - 요청·응답·예외 로그가 같은 trace-id와 표시용 요청 ID를 갖고 trace-id는 응답에 없다 (OPS-11)")
class RequestLogMdcTest : BaseControllerTest() {

    @Test
    fun `형식 밖 요청 ID - 응답 헤더는 원본, 요청·응답·예외 로그는 정규화 값과 같은 trace-id를 갖는다`() {
        LogCapture(LoggingInterceptor::class.java).use { requests ->
            LogCapture(BaseExceptionHandler::class.java).use { errors ->
                val response = invalidCheckId("a b/c")

                val traceId = requestLine(requests, "POST /api/v1/members/check-id", "a_b_c")
                assertThat(response.header(REQUEST_ID_HEADER)).isEqualTo("a b/c")
                assertThat(errors.events(Level.WARN).single().mdcPropertyMap).containsEntry(TRACE_ID_KEY, traceId)
                assertResponseLine(requests, traceId, "400 BAD_REQUEST")
                assertTraceIdNotExposed(response, traceId)
            }
        }
    }

    @Test
    fun `요청 ID를 보내지 않으면 생성한 응답 헤더 값이 로그의 요청 ID이고 trace-id가 그 값으로 시작한다`() {
        LogCapture(LoggingInterceptor::class.java).use { requests ->
            val response = RestAssured.given().get("/api/v1/boards")

            val generated = response.header(REQUEST_ID_HEADER)
            val traceId = requestLine(requests, "GET /api/v1/boards", generated)
            assertThat(traceId).startsWith(generated)
            assertResponseLine(requests, traceId, "200 OK")
            assertTraceIdNotExposed(response, traceId)
        }
    }

    private fun invalidCheckId(requestId: String): Response {
        return RestAssured.given()
            .header(REQUEST_ID_HEADER, requestId)
            .contentType(ContentType.JSON)
            .body("""{"memberId":"invalid_id!"}""")
            .post("/api/v1/members/check-id")
    }

    private fun requestLine(capture: LogCapture, message: String, requestId: String): String {
        val event = capture.events(Level.INFO).single { it.formattedMessage == message }
        assertThat(event.mdcPropertyMap).containsEntry(REQUEST_ID_KEY, requestId)
        val traceId = event.mdcPropertyMap.getValue(TRACE_ID_KEY)
        assertThat(traceId).matches(UUID_PATTERN)
        return traceId
    }

    private fun assertResponseLine(capture: LogCapture, traceId: String, status: String) {
        await().atMost(Duration.ofSeconds(5)).until { responseLines(capture, traceId).isNotEmpty() }
        assertThat(responseLines(capture, traceId).single().formattedMessage).matches("Response $status \\(\\d+ms\\)")
    }

    private fun responseLines(capture: LogCapture, traceId: String): List<ILoggingEvent> {
        return capture.events(Level.INFO).filter {
            it.formattedMessage.startsWith("Response ") && it.mdcPropertyMap[TRACE_ID_KEY] == traceId
        }
    }

    private fun assertTraceIdNotExposed(response: Response, traceId: String) {
        assertThat(response.headers.asList().map { it.value }).noneMatch { it.contains(traceId) }
        assertThat(response.asString()).doesNotContain(traceId)
    }

    private companion object {
        const val UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}"
    }
}
