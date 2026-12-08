package com.example.mykku.admin.config

import jakarta.servlet.http.HttpServletRequest
import java.net.URI

object AdminRequestOrigin {

    private const val SEC_FETCH_SITE = "Sec-Fetch-Site"
    private const val ORIGIN = "Origin"
    private const val REFERER = "Referer"
    private const val HOST = "Host"
    private val SAFE_METHODS = setOf("GET", "HEAD", "OPTIONS")
    private val SAME_ORIGIN_SITES = setOf("same-origin", "none")

    fun isCrossOriginWrite(request: HttpServletRequest, allowedOrigin: String): Boolean {
        if (request.method.uppercase() in SAFE_METHODS) {
            return false
        }
        val site = request.getHeader(SEC_FETCH_SITE)?.trim()?.lowercase()
        if (!site.isNullOrEmpty()) {
            return site !in SAME_ORIGIN_SITES
        }
        val source = request.getHeader(ORIGIN) ?: request.getHeader(REFERER) ?: return false
        return hostOf(source) !in allowedHosts(request, allowedOrigin)
    }

    private fun allowedHosts(request: HttpServletRequest, allowedOrigin: String): Set<String?> =
        setOfNotNull(hostHeaderOf(request), hostOf(allowedOrigin))

    private fun hostHeaderOf(request: HttpServletRequest): String? =
        request.getHeader(HOST)?.trim()?.takeIf { it.isNotEmpty() }?.let { hostOf("//$it") }

    private fun hostOf(value: String): String? =
        runCatching { URI(value.trim()) }.getOrNull()?.host?.lowercase()
}
