package com.example.mykku.config

import com.example.mykku.BaseControllerTest
import com.example.mykku.config.ExpectedInterceptorChains.ADMIN_CHAIN
import com.example.mykku.config.ExpectedInterceptorChains.API_CHAIN
import com.example.mykku.config.ExpectedInterceptorChains.OSIV
import com.example.mykku.config.ExpectedInterceptorChains.OTHER_REQUESTS
import com.example.mykku.config.ExpectedInterceptorChains.OtherRequest
import com.example.mykku.config.ExpectedInterceptorChains.RESOURCE_CHAIN
import com.example.mykku.contract.support.Endpoint
import com.example.mykku.contract.support.HandlerCatalog
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.ApplicationContext
import org.springframework.core.annotation.AnnotationAwareOrderComparator
import org.springframework.orm.jpa.support.OpenEntityManagerInViewFilter
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.HandlerExecutionChain
import org.springframework.web.servlet.HandlerMapping
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping

@DisplayName("OSIV 끔 실행 확인 - osivOffTest 태스크에서만 돈다: OSIV 빈이 없고 어느 요청 체인에도 OSIV가 없다 (ARCH-02)")
@EnabledIfSystemProperty(
    named = "osivOffTest",
    matches = "true",
    disabledReason = "osivOffTest 태스크에서만 돈다(그 태스크가 테스트 JVM에 spring.jpa.open-in-view=false와 osivOffTest=true를 넘긴다)"
)
class OpenEntityManagerInViewOffRunTest : BaseControllerTest() {

    @Autowired
    private lateinit var context: ApplicationContext

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private lateinit var handlerMapping: RequestMappingHandlerMapping

    @Autowired
    private lateinit var handlerAdapter: RequestMappingHandlerAdapter

    @Test
    fun `spring_jpa_open-in-view는 false로 풀린다`() {
        assertThat(context.environment.getProperty(PROPERTY)).`as`(GUIDE).isEqualTo("false")
    }

    @Test
    fun `OSIV 인터셉터 빈·필터 빈·email-auth 제외 설정자가 컨텍스트에 없다`() {
        assertThat(context.getBeansOfType(OpenEntityManagerInViewInterceptor::class.java)).`as`(GUIDE).isEmpty()
        assertThat(context.getBeansOfType(OpenEntityManagerInViewFilter::class.java)).isEmpty()
        assertThat(context.containsBean(CONFIGURER)).isFalse()
    }

    @Test
    fun `각 RequestMapping 엔드포인트는 켬 실행의 경로별 체인에서 OSIV만 빠진 체인을 지난다`() {
        val endpoints = catalog().endpoints

        assertThat(endpoints.map(::chainOf)).`as`(GUIDE).contains(ADMIN_CHAIN - OSIV, API_CHAIN - OSIV)
        assertThat(endpoints).allSatisfy {
            assertThat(chainOf(it)).`as`(keyOf(it)).isEqualTo(ExpectedInterceptorChains.of(it) - OSIV)
        }
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource("POST, /api/v1/feeds", "GET, /api/v1/feeds/{feedId}", "POST, /api/v1/email-auth/login")
    fun `피드와 email-auth 엔드포인트의 체인에 OSIV가 없다`(method: String, pattern: String) {
        assertThat(chainOf(catalog().find(method, pattern))).isEqualTo(API_CHAIN - OSIV)
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("otherRequests")
    fun `RequestMapping 밖의 요청도 켬 실행 체인에서 OSIV만 빠진 체인을 지난다`(
        method: String,
        path: String,
        expected: List<String>
    ) {
        assertThat(dispatchedChain(method, path)).isEqualTo(expected)
    }

    private fun catalog(): HandlerCatalog = HandlerCatalog(handlerMapping, handlerAdapter)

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

    private fun keyOf(endpoint: Endpoint): String = "${endpoint.method} ${endpoint.pattern} ${endpoint.produces}"

    companion object {
        private const val PROPERTY = "spring.jpa.open-in-view"
        private const val CONFIGURER = "openEntityManagerInViewInterceptorConfigurer"
        private const val GUIDE = "이 클래스는 테스트 JVM에 spring.jpa.open-in-view=false와 osivOffTest=true를 넘기는 " +
            "osivOffTest 태스크에서만 돈다(IDE에서 직접 켤 때도 두 JVM 속성을 함께 넣는다)"
        private val EMAIL_AUTH_UNKNOWN = OtherRequest("GET", "/api/v1/email-auth/unknown", RESOURCE_CHAIN)

        @JvmStatic
        fun otherRequests(): List<Arguments> =
            (OTHER_REQUESTS + EMAIL_AUTH_UNKNOWN).map { Arguments.of(it.method, it.path, it.chain - OSIV) }
    }
}
