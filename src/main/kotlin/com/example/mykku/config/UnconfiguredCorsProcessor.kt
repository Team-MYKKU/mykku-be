package com.example.mykku.config

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.server.ServletServerHttpResponse
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.CorsUtils
import org.springframework.web.cors.DefaultCorsProcessor

class UnconfiguredCorsProcessor : DefaultCorsProcessor() {

    override fun processRequest(
        config: CorsConfiguration?,
        request: HttpServletRequest,
        response: HttpServletResponse
    ): Boolean {
        if (config != null) {
            return super.processRequest(config, request, response)
        }
        addVaryHeaders(response)
        if (!rejectsWithoutConfiguration(request, response)) {
            return true
        }
        rejectRequest(ServletServerHttpResponse(response))
        return false
    }

    private fun addVaryHeaders(response: HttpServletResponse) {
        val present = response.getHeaders(HttpHeaders.VARY)
        VARY_HEADERS.filterNot { it in present }.forEach { response.addHeader(HttpHeaders.VARY, it) }
    }

    private fun rejectsWithoutConfiguration(request: HttpServletRequest, response: HttpServletResponse): Boolean {
        val corsRequest = try {
            CorsUtils.isCorsRequest(request)
        } catch (exception: IllegalArgumentException) {
            return true
        }
        if (!corsRequest || response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN) != null) {
            return false
        }
        return CorsUtils.isPreFlightRequest(request)
    }

    private companion object {
        val VARY_HEADERS = listOf(
            HttpHeaders.ORIGIN,
            HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
            HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS
        )
    }
}
