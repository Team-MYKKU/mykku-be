package com.example.mykku.config

import com.example.mykku.BaseControllerTest
import com.example.mykku.contract.support.Endpoint
import com.example.mykku.contract.support.HandlerCatalog
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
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
    disabledReason = "osivOffTest 태스크(spring.jpa.open-in-view=false, -DosivOffTest=true)에서만 돈다"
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
    fun `모든 RequestMapping 엔드포인트는 켬 실행 체인에서 OSIV만 빠진 어드민 또는 API 체인을 지난다`() {
        val chains = catalog().endpoints.associate { keyOf(it) to chainOf(it) }

        assertThat(chains.values.toSet()).`as`(GUIDE).containsExactlyInAnyOrder(API_CHAIN, ADMIN_CHAIN)
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource("POST, /api/v1/feeds", "GET, /api/v1/feeds/{feedId}", "POST, /api/v1/email-auth/login")
    fun `피드와 email-auth 엔드포인트의 체인에 OSIV가 없다`(method: String, pattern: String) {
        assertThat(chainOf(catalog().find(method, pattern))).isEqualTo(API_CHAIN)
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource("GET, /docs", "GET, /docs/index.html", "GET, /favicon.ico", "GET, /api/v1/email-auth/unknown")
    fun `RequestMapping 밖의 요청 체인에도 OSIV가 없다`(method: String, path: String) {
        assertThat(dispatchedChain(method, path)).isNotEmpty().noneMatch { it.contains(OSIV_INTERCEPTOR) }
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

    private companion object {
        const val PROPERTY = "spring.jpa.open-in-view"
        const val CONFIGURER = "openEntityManagerInViewInterceptorConfigurer"
        const val OSIV_INTERCEPTOR = "OpenEntityManagerInViewInterceptor"
        const val GUIDE = "이 클래스는 spring.jpa.open-in-view=false를 넣는 osivOffTest 태스크에서만 돈다" +
            "(기본 test는 빼고, 그 밖의 실행은 -DosivOffTest=true가 없으면 건너뛴다)"
        val API_CHAIN = listOf(
            "LoggingInterceptor", "ConversionServiceExposingInterceptor", "ResourceUrlProviderExposingInterceptor"
        )
        val ADMIN_CHAIN = listOf("AdminInterceptor") + API_CHAIN
    }
}
