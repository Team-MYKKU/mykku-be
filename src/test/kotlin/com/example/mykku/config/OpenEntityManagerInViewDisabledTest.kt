package com.example.mykku.config

import com.example.mykku.BaseControllerTest
import com.example.mykku.config.ExpectedInterceptorChains.API_CHAIN
import com.example.mykku.config.ExpectedInterceptorChains.OSIV
import com.example.mykku.contract.support.HandlerCatalog
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean
import org.springframework.context.ApplicationContext
import org.springframework.core.io.ClassPathResource
import org.springframework.orm.jpa.support.OpenEntityManagerInViewFilter
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping

@DisplayName("OSIV는 운영 설정(application-dev.yml)과 기본 테스트 설정에서 모두 꺼져 있다 (ARCH-02)")
class OpenEntityManagerInViewDisabledTest : BaseControllerTest() {

    @Autowired
    private lateinit var context: ApplicationContext

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private lateinit var handlerMapping: RequestMappingHandlerMapping

    @Autowired
    private lateinit var handlerAdapter: RequestMappingHandlerAdapter

    @Test
    fun `운영 프로필 설정 파일이 spring_jpa_open-in-view를 false로 둔다`() {
        val dev = YamlPropertiesFactoryBean().apply { setResources(ClassPathResource(DEV_PROFILE)) }.getObject()!!

        assertThat(dev.getProperty(PROPERTY)).isEqualTo("false")
    }

    @Test
    fun `기본 테스트 컨텍스트는 spring_jpa_open-in-view가 false로 풀리고 OSIV 빈이 없다`() {
        assertThat(context.environment.getProperty(PROPERTY)).isEqualTo("false")
        assertThat(context.getBeansOfType(OpenEntityManagerInViewInterceptor::class.java)).isEmpty()
        assertThat(context.getBeansOfType(OpenEntityManagerInViewFilter::class.java)).isEmpty()
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource("POST, /api/v1/feeds", "DELETE, /api/v1/members/me", "GET, /api/v1/members/me/events")
    fun `앱 엔드포인트의 인터셉터 체인에 OSIV가 없다`(method: String, pattern: String) {
        val endpoint = HandlerCatalog(handlerMapping, handlerAdapter).find(method, pattern)

        val chain = InterceptorChains.describe(handlerMapping.getHandler(InterceptorChains.sampleRequest(endpoint))!!)

        assertThat(chain).isEqualTo(API_CHAIN - OSIV)
    }

    private companion object {
        const val PROPERTY = "spring.jpa.open-in-view"
        const val DEV_PROFILE = "application-dev.yml"
    }
}
