package com.example.mykku.admin.config

import jakarta.servlet.http.HttpServletRequest
import java.net.URI

object AdminRequestOrigin {

    private const val SEC_FETCH_SITE = "Sec-Fetch-Site"
    private const val ORIGIN = "Origin"
    private const val REFERER = "Referer"
    private const val HOST = "Host"
    private const val DEFAULT_PORT = -1
    private val DEFAULT_PORTS = mapOf("http" to 80, "https" to 443)
    private val SAFE_METHODS = setOf("GET", "HEAD", "OPTIONS")
    private val SAME_ORIGIN_SITES = setOf("same-origin", "none")

    fun isCrossOriginWrite(request: HttpServletRequest, allowedOrigin: String): Boolean {
        if (request.method.uppercase() in SAFE_METHODS) {
            return false
        }
        val source = request.getHeader(ORIGIN) ?: request.getHeader(REFERER)
        val sourceOrigin = source?.let { originOf(it) }
        if (sourceOrigin != null && sourceOrigin == originOf(allowedOrigin)) {
            return false
        }
        return isCrossOriginBySiteOrHost(request, source, sourceOrigin)
    }

    private fun isCrossOriginBySiteOrHost(
        request: HttpServletRequest,
        source: String?,
        sourceOrigin: Origin?
    ): Boolean {
        val site = request.getHeader(SEC_FETCH_SITE)?.trim()?.lowercase()
        if (!site.isNullOrEmpty()) {
            return site !in SAME_ORIGIN_SITES
        }
        if (source == null) {
            return false
        }
        return sourceOrigin == null || !sameHostAndPort(sourceOrigin, hostHeaderOf(request))
    }

    /**
     * 앱은 TLS를 끝낸 프록시 뒤에서 http로 받고 바깥 scheme을 모른다(RemoteIpValve protocolHeader 없음).
     * 그래서 Host 헤더와는 호스트와 포트만 비교한다. 기본 포트(80·443)와 포트 생략은 같게 본다.
     */
    private fun sameHostAndPort(source: Origin, host: Origin?): Boolean =
        host != null && source.host == host.host && source.port == host.port

    private fun hostHeaderOf(request: HttpServletRequest): Origin? =
        request.getHeader(HOST)?.trim()?.takeIf { it.isNotEmpty() }?.let { originOf("//$it") }

    private fun originOf(value: String): Origin? {
        val uri = runCatching { URI(value.trim()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val scheme = uri.scheme?.lowercase()
        val defaultPort = uri.port == DEFAULT_PORTS[scheme] || (scheme == null && uri.port in DEFAULT_PORTS.values)
        val port = if (defaultPort) DEFAULT_PORT else uri.port
        return Origin(scheme, host, port)
    }

    private data class Origin(val scheme: String?, val host: String, val port: Int)
}
