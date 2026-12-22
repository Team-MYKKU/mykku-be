package com.example.mykku.config

import com.example.mykku.BaseControllerTest
import com.example.mykku.config.ExpectedInterceptorChains.ADMIN_CHAIN
import com.example.mykku.config.ExpectedInterceptorChains.API_CHAIN
import com.example.mykku.config.ExpectedInterceptorChains.OSIV
import com.example.mykku.config.ExpectedInterceptorChains.OTHER_REQUESTS
import com.example.mykku.config.ExpectedInterceptorChains.RESOURCE_CHAIN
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
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor
import org.springframework.test.context.TestPropertySource
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.HandlerExecutionChain
import org.springframework.web.servlet.HandlerMapping
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping

@DisplayName(
    "OSIV를 켜면(spring.jpa.open-in-view=true) 요청마다 지나는 인터셉터 체인 고정 - 운영·기본 테스트는 끔(ARCH-02), " +
        "켬 설정의 email-auth 제외 배선 (BUG-08)"
)
@TestPropertySource(properties = ["spring.jpa.open-in-view=true"])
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
    fun `email-auth 엔드포인트 6개와 그 아래 없는 경로는 다른 API 체인에서 OSIV 인터셉터만 빠진 체인을 지난다`() {
        val chains = endpoints().filter(::isEmailAuth).map(::chainOf)

        assertThat(chains).hasSize(EMAIL_AUTH_ENDPOINTS).containsOnly(API_CHAIN - OSIV)
        assertThat(dispatchedChain("GET", "/api/v1/email-auth/unknown")).isEqualTo(RESOURCE_CHAIN - OSIV)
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

    private fun expectedChain(endpoint: Endpoint): List<String> = ExpectedInterceptorChains.of(endpoint)

    private fun isEmailAuth(endpoint: Endpoint): Boolean {
        return endpoint.pattern.startsWith(EMAIL_AUTH_PREFIX)
    }

    private fun keyOf(endpoint: Endpoint): String {
        return "${endpoint.method} ${endpoint.pattern} ${endpoint.produces}"
    }

    companion object {
        private const val EMAIL_AUTH_PREFIX = "/api/v1/email-auth/"
        private const val EMAIL_AUTH_ENDPOINTS = 6

        @JvmStatic
        fun otherRequests(): List<Arguments> = OTHER_REQUESTS.map { Arguments.of(it.method, it.path, it.chain) }
    }
}
