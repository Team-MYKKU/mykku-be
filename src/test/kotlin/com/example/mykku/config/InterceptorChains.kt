package com.example.mykku.config

import com.example.mykku.contract.support.Endpoint
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.web.context.request.WebRequestInterceptor
import org.springframework.web.servlet.HandlerExecutionChain
import org.springframework.web.servlet.HandlerInterceptor
import org.springframework.web.servlet.handler.WebRequestHandlerInterceptorAdapter
import org.springframework.web.util.ServletRequestPathUtils

object InterceptorChains {

    fun describe(chain: HandlerExecutionChain): List<String> = chain.interceptorList.map(::describe)

    fun webRequestInterceptors(chain: HandlerExecutionChain): List<WebRequestInterceptor> =
        chain.interceptorList.filterIsInstance<WebRequestHandlerInterceptorAdapter>().map(::adapted)

    fun request(method: String, path: String): MockHttpServletRequest {
        val request = MockHttpServletRequest(method, path)
        request.addHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
        ServletRequestPathUtils.parseAndCache(request)
        return request
    }

    fun sampleRequest(endpoint: Endpoint): MockHttpServletRequest {
        val method = endpoint.method.takeUnless { it == ANY_METHOD } ?: "GET"
        val request = MockHttpServletRequest(method, endpoint.pattern.replace(PATH_VARIABLE, SAMPLE_VALUE))
        positive(endpoint.consumes)?.let { request.contentType = it }
        request.addHeader(HttpHeaders.ACCEPT, positive(endpoint.produces) ?: MediaType.APPLICATION_JSON_VALUE)
        samples(endpoint.params).forEach { (name, value) -> request.addParameter(name, value) }
        samples(endpoint.headers).forEach { (name, value) -> request.addHeader(name, value) }
        ServletRequestPathUtils.parseAndCache(request)
        return request
    }

    private fun describe(interceptor: HandlerInterceptor): String = when (interceptor) {
        is WebRequestHandlerInterceptorAdapter ->
            "${interceptor.javaClass.simpleName}(${adapted(interceptor).javaClass.simpleName})"
        else -> interceptor.javaClass.simpleName
    }

    private fun adapted(adapter: WebRequestHandlerInterceptorAdapter): WebRequestInterceptor =
        ReflectionTestUtils.getField(adapter, REQUEST_INTERCEPTOR_FIELD) as WebRequestInterceptor

    private fun positive(expressions: List<String>): String? = expressions.firstOrNull { !it.startsWith(NEGATION) }

    private fun samples(expressions: List<String>): List<Pair<String, String>> = expressions
        .filterNot { it.startsWith(NEGATION) || it.contains("$NEGATION=") }
        .map { it.substringBefore('=') to it.substringAfter('=', SAMPLE_VALUE) }

    private const val ANY_METHOD = "*"
    private const val NEGATION = "!"
    private const val SAMPLE_VALUE = "1"
    private const val REQUEST_INTERCEPTOR_FIELD = "requestInterceptor"
    private val PATH_VARIABLE = Regex("\\{[^}]+}")
}
