package com.example.mykku.common.exception

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.web.servlet.HandlerExceptionResolver
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("C402 응답 동일성 - 설명을 additionalMessage로 넘긴 C402 CommonException과 IllegalArgumentException (TEST-066)")
class InternalServerErrorEquivalenceTest : BaseControllerTest() {

    @Autowired
    @Qualifier("handlerExceptionResolver")
    private lateinit var exceptionResolver: HandlerExceptionResolver

    @Test
    fun `앱 예외 처리기는 두 예외에 같은 상태·Content-Type·본문 바이트로 응답하고 설명은 본문에 넣지 않는다`() {
        val fromCommon = resolve(CommonException(CommonErrorCode.INTERNAL_SERVER_ERROR, additionalMessage = DETAIL))
        val fromRequire = resolve(IllegalArgumentException(DETAIL))

        assertThat(fromCommon).isEqualTo(fromRequire)
        assertThat(fromCommon).isEqualTo(Resolved(500, "application/json", C402_BODY.toByteArray(UTF_8).toList()))
    }

    @Test
    fun `C402 CommonException의 additionalMessage는 응답이 아니라 ERROR 로그에만 남는다`() {
        val errors = LogCapture(BaseExceptionHandler::class.java).use { logs ->
            resolve(CommonException(CommonErrorCode.INTERNAL_SERVER_ERROR, additionalMessage = DETAIL))
            logs.events(Level.ERROR)
        }

        assertThat(errors.map { it.formattedMessage }).containsExactly("CommonException[C402]: $DETAIL")
        assertThat(errors.single().throwableProxy).isNotNull()
    }

    private fun resolve(exception: Exception): Resolved {
        val response = MockHttpServletResponse()
        exceptionResolver.resolveException(MockHttpServletRequest("GET", PATH), response, null, exception)
        return Resolved(response.status, response.contentType, response.contentAsByteArray.toList())
    }

    private data class Resolved(val status: Int, val contentType: String?, val body: List<Byte>)

    private companion object {
        const val PATH = "/api/v1/notifications"
        const val DETAIL = "Notification content exceeds maximum length of 500 characters"
        val C402_BODY = CommonErrorCode.INTERNAL_SERVER_ERROR
            .let { """{"code":"${it.code}","message":"${it.message}"}""" }
    }
}
