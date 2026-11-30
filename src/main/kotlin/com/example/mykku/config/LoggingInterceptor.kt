package com.example.mykku.config

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.web.servlet.HandlerInterceptor

@Component
class LoggingInterceptor : HandlerInterceptor {

    private val logger = LoggerFactory.getLogger(LoggingInterceptor::class.java)

    companion object {
        private const val START_TIME_ATTRIBUTE = "startTime"
    }

    override fun preHandle(
        request: HttpServletRequest,
        response: HttpServletResponse,
        handler: Any
    ): Boolean {
        val startTime = System.currentTimeMillis()
        request.setAttribute(START_TIME_ATTRIBUTE, startTime)

        logger.info(requestLine(request))

        return true
    }

    private fun requestLine(request: HttpServletRequest): String {
        val method = request.method
        val uri = request.requestURI
        val queryString = request.queryString

        return if (queryString != null) {
            "$method $uri?$queryString"
        } else {
            "$method $uri"
        }
    }

    override fun afterCompletion(
        request: HttpServletRequest,
        response: HttpServletResponse,
        handler: Any,
        ex: Exception?
    ) {
        val startTime = request.getAttribute(START_TIME_ATTRIBUTE) as? Long ?: return
        val duration = System.currentTimeMillis() - startTime

        val status = response.status
        val statusText = getStatusText(status)

        logger.info("Response $status $statusText (${duration}ms)")
    }

    private fun getStatusText(status: Int): String {
        if (status in 200..299) return "OK"
        if (status in 300..399) return "REDIRECT"
        if (status in 500..599) return "SERVER_ERROR"

        return when (status) {
            400 -> "BAD_REQUEST"
            401 -> "UNAUTHORIZED"
            403 -> "FORBIDDEN"
            404 -> "NOT_FOUND"
            in 400..499 -> "CLIENT_ERROR"
            else -> "UNKNOWN"
        }
    }
}
