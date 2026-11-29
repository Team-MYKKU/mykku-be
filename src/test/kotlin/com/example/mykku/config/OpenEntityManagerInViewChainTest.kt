package com.example.mykku.config

import com.example.mykku.BaseControllerTest
import com.example.mykku.contract.support.Endpoint
import com.example.mykku.contract.support.HandlerCatalog
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.ApplicationContext
import org.springframework.core.annotation.AnnotationAwareOrderComparator
import org.springframework.http.server.PathContainer
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.HandlerExecutionChain
import org.springframework.web.servlet.HandlerMapping
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping
import org.springframework.web.util.pattern.PathPatternParser

@DisplayName("OSIV 인터셉터 체인 고정 - 요청마다 지나는 인터셉터 종류·순서 (BUG-08 email-auth OSIV 제외 전 비교 기준)")
class OpenEntityManagerInViewChainTest : BaseControllerTest() {

    @Autowired
    private lateinit var context: ApplicationContext

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private lateinit var handlerMapping: RequestMappingHandlerMapping

    @Autowired
    private lateinit var handlerAdapter: RequestMappingHandlerAdapter

    @Test
    fun `email-auth 밖의 모든 엔드포인트는 어드민 세션 대상이면 AdminInterceptor부터, 아니면 LoggingInterceptor부터 지금 체인을 지난다`() {
        val endpoints = endpoints().filterNot(::isEmailAuth)

        assertThat(endpoints.map(::chainOf)).contains(ADMIN_CHAIN, API_CHAIN)
        assertThat(endpoints).allSatisfy { assertThat(chainOf(it)).`as`(keyOf(it)).isEqualTo(expectedChain(it)) }
    }

    @Test
    @DisplayName("현재 동작 - email-auth 엔드포인트 6개와 그 아래 없는 경로도 다른 API와 같은 체인(OSIV 포함)을 지난다")
    fun `현재 동작 - email-auth 엔드포인트 6개와 그 아래 없는 경로도 다른 API와 같은 체인(OSIV 포함)을 지난다`() {
        val chains = endpoints().filter(::isEmailAuth).map(::chainOf)

        assertThat(chains).hasSize(EMAIL_AUTH_ENDPOINTS).containsOnly(API_CHAIN)
        assertThat(dispatchedChain("GET", "/api/v1/email-auth/unknown")).isEqualTo(RESOURCE_CHAIN)
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("otherRequests")
    fun `RequestMapping 밖의 요청(문서 이동·문서·정적 리소스·email-auth 닮은 경로·actuator)도 지금 체인을 지난다`(
        method: String,
        path: String,
        expected: List<String>
    ) {
        assertThat(dispatchedChain(method, path)).isEqualTo(expected)
    }

    @Test
    fun `체인 속 OSIV 인터셉터는 컨텍스트에 하나뿐인 OpenEntityManagerInViewInterceptor 빈 그 자체다`() {
        val beans = context.getBeansOfType(OpenEntityManagerInViewInterceptor::class.java).values
        val endpoint = endpoints().first { !isEmailAuth(it) && expectedChain(it) == API_CHAIN }

        val adapted = InterceptorChains.webRequestInterceptors(handlerChain(endpoint))

        assertThat(beans).hasSize(1)
        assertThat(adapted).singleElement().isSameAs(beans.single())
    }

    private fun endpoints(): List<Endpoint> = HandlerCatalog(handlerMapping, handlerAdapter).endpoints

    private fun chainOf(endpoint: Endpoint): List<String> = InterceptorChains.describe(handlerChain(endpoint))

    private fun handlerChain(endpoint: Endpoint): HandlerExecutionChain {
        val chain = checkNotNull(handlerMapping.getHandler(InterceptorChains.sampleRequest(endpoint))) {
            "${keyOf(endpoint)} 표본 요청이 핸들러로 가지 않습니다"
        }
        check((chain.handler as? HandlerMethod)?.method == endpoint.handlerMethod.method) {
            "${keyOf(endpoint)} 표본 요청이 다른 핸들러로 갑니다: ${chain.handler}"
        }
        return chain
    }

    private fun dispatchedChain(method: String, path: String): List<String> {
        val request = InterceptorChains.request(method, path)
        val chain = handlerMappings().firstNotNullOfOrNull { it.getHandler(request) }
        return InterceptorChains.describe(checkNotNull(chain) { "$method $path 요청을 받는 핸들러가 없습니다" })
    }

    private fun handlerMappings(): List<HandlerMapping> =
        context.getBeansOfType(HandlerMapping::class.java).values.sortedWith(AnnotationAwareOrderComparator.INSTANCE)

    private fun expectedChain(endpoint: Endpoint): List<String> =
        if (isAdminSessionTarget(endpoint.pattern)) ADMIN_CHAIN else API_CHAIN

    private fun isAdminSessionTarget(pattern: String): Boolean {
        val path = PathContainer.parsePath(pattern)
        return ADMIN_SESSION.matches(path) && ADMIN_PUBLIC.none { it.matches(path) }
    }

    private fun isEmailAuth(endpoint: Endpoint): Boolean = endpoint.pattern.startsWith(EMAIL_AUTH_PREFIX)

    private fun keyOf(endpoint: Endpoint): String = "${endpoint.method} ${endpoint.pattern} ${endpoint.produces}"

    companion object {
        private const val EMAIL_AUTH_PREFIX = "/api/v1/email-auth/"
        private const val EMAIL_AUTH_ENDPOINTS = 6
        private const val OSIV = "WebRequestHandlerInterceptorAdapter(OpenEntityManagerInViewInterceptor)"
        private val PARSER = PathPatternParser.defaultInstance
        private val ADMIN_SESSION = PARSER.parse("/admin/**")
        private val ADMIN_PUBLIC = listOf("/admin/login", "/admin/api/login", "/admin/static/**").map(PARSER::parse)
        private val API_CHAIN = listOf(
            "LoggingInterceptor", OSIV, "ConversionServiceExposingInterceptor", "ResourceUrlProviderExposingInterceptor"
        )
        private val ADMIN_CHAIN = listOf("AdminInterceptor") + API_CHAIN
        private val VIEW_CHAIN = listOf("PathExposingHandlerInterceptor") + API_CHAIN
        private val RESOURCE_CHAIN = listOf("CorsInterceptor", "PathExposingHandlerInterceptor") + API_CHAIN
        private val ACTUATOR_CHAIN = emptyList<String>()

        @JvmStatic
        fun otherRequests(): List<Arguments> = listOf(
            Arguments.of("GET", "/docs", VIEW_CHAIN),
            Arguments.of("GET", "/docs/index.html", RESOURCE_CHAIN),
            Arguments.of("GET", "/favicon.ico", RESOURCE_CHAIN),
            Arguments.of("GET", "/api/v1/email-authx/send-code", RESOURCE_CHAIN),
            Arguments.of("POST", "/api/v1/email-auth-other/send-code", RESOURCE_CHAIN),
            Arguments.of("GET", "/actuator/health", ACTUATOR_CHAIN)
        )
    }
}
