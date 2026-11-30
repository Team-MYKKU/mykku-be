package com.example.mykku.config

import com.example.mykku.contract.support.Endpoint
import org.springframework.http.server.PathContainer
import org.springframework.web.util.pattern.PathPatternParser

object ExpectedInterceptorChains {

    const val OSIV = "WebRequestHandlerInterceptorAdapter(OpenEntityManagerInViewInterceptor)"
    val API_CHAIN = listOf(
        "LoggingInterceptor", OSIV, "ConversionServiceExposingInterceptor", "ResourceUrlProviderExposingInterceptor"
    )
    val ADMIN_CHAIN = listOf("AdminInterceptor") + API_CHAIN
    val RESOURCE_CHAIN = listOf("CorsInterceptor", "PathExposingHandlerInterceptor") + API_CHAIN
    private val VIEW_CHAIN = listOf("PathExposingHandlerInterceptor") + API_CHAIN
    val OTHER_REQUESTS = listOf(
        OtherRequest("GET", "/docs", VIEW_CHAIN),
        OtherRequest("GET", "/docs/index.html", RESOURCE_CHAIN),
        OtherRequest("GET", "/favicon.ico", RESOURCE_CHAIN),
        OtherRequest("GET", "/api/v1/email-authx/send-code", RESOURCE_CHAIN),
        OtherRequest("POST", "/api/v1/email-auth-other/send-code", RESOURCE_CHAIN),
        OtherRequest("GET", "/actuator/health", emptyList())
    )

    private val PARSER = PathPatternParser.defaultInstance
    private val ADMIN_SESSION = PARSER.parse("/admin/**")
    private val ADMIN_PUBLIC = listOf("/admin/login", "/admin/api/login", "/admin/static/**").map(PARSER::parse)

    fun of(endpoint: Endpoint): List<String> = if (isAdminSessionTarget(endpoint.pattern)) ADMIN_CHAIN else API_CHAIN

    private fun isAdminSessionTarget(pattern: String): Boolean {
        val path = PathContainer.parsePath(pattern)
        return ADMIN_SESSION.matches(path) && ADMIN_PUBLIC.none { it.matches(path) }
    }

    data class OtherRequest(val method: String, val path: String, val chain: List<String>)
}
