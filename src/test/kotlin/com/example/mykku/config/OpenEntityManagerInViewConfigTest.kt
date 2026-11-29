package com.example.mykku.config

import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mockito.mock
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.boot.test.context.runner.WebApplicationContextRunner
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.web.context.request.WebRequestInterceptor
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import org.springframework.web.servlet.handler.MappedInterceptor
import org.springframework.web.servlet.handler.WebRequestHandlerInterceptorAdapter

@DisplayName("email-auth 경로만 뺀 OSIV 설정 - spring.jpa.open-in-view 의미와 등록 모양은 Boot 기본과 같다 (BUG-08)")
class OpenEntityManagerInViewConfigTest {

    private val webContext = WebApplicationContextRunner()
        .withUserConfiguration(OpenEntityManagerInViewConfig::class.java)
        .withBean(EntityManagerFactory::class.java, { mock(EntityManagerFactory::class.java) })

    @ParameterizedTest(name = "spring.jpa.open-in-view={0}")
    @ValueSource(strings = [ABSENT, "true"])
    fun `속성이 없거나 true면 OSIV 인터셉터 빈과 그 설정자를 하나씩 둔다`(value: String) {
        val runner = if (value == ABSENT) webContext else webContext.withPropertyValues("$PROPERTY=$value")

        runner.run { context ->
            assertThat(context).hasSingleBean(OpenEntityManagerInViewInterceptor::class.java)
            assertThat(context).hasBean(CONFIGURER)
        }
    }

    @Test
    fun `속성이 false면 OSIV 인터셉터 빈도 설정자도 두지 않는다`() {
        webContext.withPropertyValues("$PROPERTY=false").run { context ->
            assertThat(context).doesNotHaveBean(OpenEntityManagerInViewInterceptor::class.java)
            assertThat(context).doesNotHaveBean(CONFIGURER)
        }
    }

    @Test
    fun `서블릿 웹 애플리케이션이 아니면 두지 않는다`() {
        ApplicationContextRunner().withUserConfiguration(OpenEntityManagerInViewConfig::class.java).run { context ->
            assertThat(context).doesNotHaveBean(OpenEntityManagerInViewInterceptor::class.java)
            assertThat(context).doesNotHaveBean(CONFIGURER)
        }
    }

    @Test
    fun `설정자는 그 빈을 WebRequestInterceptor로 한 번 등록하고 포함 경로 없이 email-auth 경로만 뺀다`() {
        webContext.run { context ->
            val registered = registeredBy(context.getBean(CONFIGURER, WebMvcConfigurer::class.java))
            val mapped = registered.single() as MappedInterceptor

            assertThat(mapped.includePathPatterns).isNull()
            assertThat(mapped.excludePathPatterns).containsExactly(EMAIL_AUTH_PATHS)
            assertThat(adapted(mapped)).isSameAs(context.getBean(OpenEntityManagerInViewInterceptor::class.java))
        }
    }

    private fun registeredBy(configurer: WebMvcConfigurer): List<*> {
        val registry = InterceptorRegistry()
        configurer.addInterceptors(registry)
        return checkNotNull(ReflectionTestUtils.invokeMethod<List<*>>(registry, GET_INTERCEPTORS))
    }

    private fun adapted(mapped: MappedInterceptor): WebRequestInterceptor {
        val adapter = mapped.interceptor as WebRequestHandlerInterceptorAdapter
        return ReflectionTestUtils.getField(adapter, REQUEST_INTERCEPTOR_FIELD) as WebRequestInterceptor
    }

    private companion object {
        const val PROPERTY = "spring.jpa.open-in-view"
        const val ABSENT = "(없음)"
        const val CONFIGURER = "openEntityManagerInViewInterceptorConfigurer"
        const val EMAIL_AUTH_PATHS = "/api/v1/email-auth/**"
        const val GET_INTERCEPTORS = "getInterceptors"
        const val REQUEST_INTERCEPTOR_FIELD = "requestInterceptor"
    }
}
