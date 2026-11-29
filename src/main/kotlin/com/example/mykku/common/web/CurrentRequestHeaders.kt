package com.example.mykku.common.web

import org.springframework.http.HttpHeaders
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes

object CurrentRequestHeaders {

    const val ABSENT = "-"

    private const val BEARER_PREFIX = "Bearer "
    private const val MAX_USER_AGENT_LENGTH = 200
    private val CONTROL_CHARACTERS = Regex("\\p{Cntrl}")

    fun userAgent(): String = header(HttpHeaders.USER_AGENT)?.let(::printable) ?: ABSENT

    fun bearerToken(): String? =
        header(HttpHeaders.AUTHORIZATION)?.takeIf { it.startsWith(BEARER_PREFIX) }?.substring(BEARER_PREFIX.length)

    private fun header(name: String): String? =
        (RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes)?.request?.getHeader(name)

    private fun printable(value: String): String = CONTROL_CHARACTERS.replace(value.take(MAX_USER_AGENT_LENGTH), "?")
}
