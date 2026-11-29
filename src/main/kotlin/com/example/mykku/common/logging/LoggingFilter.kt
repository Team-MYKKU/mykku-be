package com.example.mykku.common.logging

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import java.util.UUID
import org.slf4j.MDC
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

@Component
class LoggingFilter : OncePerRequestFilter() {

    companion object {
        private const val GENERATED_REQUEST_ID_LENGTH = 8
    }

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        val traceId = UUID.randomUUID().toString()
        val requestId = request.getHeader(RequestLogContext.REQUEST_ID_HEADER) ?: generateRequestId(traceId)

        try {
            MDC.put(RequestLogContext.REQUEST_ID_KEY, RequestLogContext.displayRequestId(requestId))
            MDC.put(RequestLogContext.TRACE_ID_KEY, traceId)

            response.setHeader(RequestLogContext.REQUEST_ID_HEADER, requestId)

            filterChain.doFilter(request, response)
        } finally {
            MDC.clear()
        }
    }

    private fun generateRequestId(traceId: String): String {
        return traceId.substring(0, GENERATED_REQUEST_ID_LENGTH)
    }
}
