package com.example.mykku.contract.mvc

import jakarta.servlet.MultipartConfigElement
import org.apache.catalina.util.ServerInfo
import org.hibernate.validator.HibernateValidator
import com.example.mykku.contract.dump.DumpSections
import com.example.mykku.contract.dump.MvcBeans
import com.example.mykku.contract.support.HandlerCatalog
import org.springframework.boot.SpringBootVersion
import org.springframework.boot.autoconfigure.web.WebProperties
import org.springframework.boot.data.autoconfigure.web.DataWebProperties
import org.springframework.boot.servlet.autoconfigure.MultipartProperties
import org.springframework.boot.servlet.autoconfigure.ServletEncodingProperties
import org.springframework.boot.tomcat.autoconfigure.TomcatServerProperties
import org.springframework.boot.web.server.autoconfigure.ServerProperties
import org.springframework.boot.webmvc.autoconfigure.WebMvcProperties
import org.springframework.context.ApplicationContext
import org.springframework.core.Ordered
import org.springframework.core.SpringVersion
import org.springframework.core.annotation.AnnotationAwareOrderComparator
import org.springframework.http.converter.AbstractHttpMessageConverter
import org.springframework.data.web.ProjectingJackson2HttpMessageConverter
import org.springframework.data.web.ProjectingJacksonHttpMessageConverter
import org.springframework.http.converter.HttpMessageConverter
import org.springframework.http.server.PathContainer
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.web.accept.ContentNegotiationManager
import org.springframework.web.accept.ContentNegotiationStrategy
import org.springframework.web.accept.FixedContentNegotiationStrategy
import org.springframework.web.accept.ParameterContentNegotiationStrategy
import org.springframework.web.filter.CharacterEncodingFilter
import org.springframework.web.multipart.MultipartResolver
import org.springframework.web.servlet.HandlerExceptionResolver
import org.springframework.web.servlet.handler.HandlerExceptionResolverComposite
import org.springframework.web.servlet.mvc.method.RequestMappingInfo
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping
import org.springframework.web.util.ServletRequestPathUtils
import org.springframework.web.util.UrlPathHelper

class MvcConfigDump(private val context: ApplicationContext) {

    fun render(): String = (mvcSections() + servletSections()).joinToString("\n")

    private fun mvcSections(): List<String> = listOf(
        section("라이브러리 버전", versions()),
        section("메시지 컨버터(핸들러 어댑터, $TEST_ONLY_CONVERTER_NOTE)", converters(adapterConverters())),
        section("메시지 컨버터(@ExceptionHandler, $TEST_ONLY_CONVERTER_NOTE)", converters(exceptionConverters())),
        section("콘텐츠 협상", contentNegotiation()),
        section("경로 매칭", pathMatching()),
        section("핸들러 매핑(순서·URL 매핑·함수형 경로, /actuator·/docs 제외)", HandlerMappingLines(context).render()),
        section("타입 변환기(핸들러 인자 타입에 닿는 프로젝트 Converter·Formatter 빈)", typeConverters()),
        section("예외 리졸버", exceptionResolvers())
    )

    private fun servletSections(): List<String> = listOf(
        section("multipart", multipart()),
        section("CharacterEncodingFilter", characterEncoding()),
        section("ServerProperties", serverProperties()),
        section("WebMvcProperties", PropertyPaths.render("spring.mvc", bean<WebMvcProperties>(), MVC_PATHS)),
        section("WebProperties", PropertyPaths.render("spring.web", bean<WebProperties>(), WEB_PATHS)),
        section("SpringDataWebProperties", PropertyPaths.render("spring.data.web", dataWebProperties(), DATA_WEB_PATHS))
    )

    private fun versions(): List<String> = listOf(
        "spring-boot ${SpringBootVersion.getVersion()}",
        "spring-framework ${SpringVersion.getVersion()}",
        "tomcat ${ServerInfo.getServerInfo()}",
        "hibernate-validator ${HibernateValidator::class.java.`package`.implementationVersion}"
    )

    private fun converters(converters: List<HttpMessageConverter<*>>): List<String> =
        converters.filterNot { isTestOnlyConverter(it) }.mapIndexed { index, converter ->
            val charset = (converter as? AbstractHttpMessageConverter<*>)?.defaultCharset?.name() ?: "-"
            "${index + 1} ${converter.javaClass.simpleName} types=${converter.supportedMediaTypes} charset=$charset"
        }

    private fun isTestOnlyConverter(converter: HttpMessageConverter<*>): Boolean =
        converter is ProjectingJackson2HttpMessageConverter || converter is ProjectingJacksonHttpMessageConverter

    private fun typeConverters(): List<String> {
        val mapping = context.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping::class.java)
        val catalog = HandlerCatalog(mapping, bean<RequestMappingHandlerAdapter>())
        return TypeConverterLines(context, BoundTypes.of(catalog)).render()
    }

    private fun adapterConverters(): List<HttpMessageConverter<*>> =
        bean<RequestMappingHandlerAdapter>().messageConverters

    private fun dataWebProperties(): DataWebProperties = bean()

    private fun serverProperties(): List<String> =
        PropertyPaths.render("server", bean<ServerProperties>(), SERVER_HEAD_PATHS) +
            PropertyPaths.render("spring.servlet.encoding", bean<ServletEncodingProperties>(), ENCODING_PATHS) +
            PropertyPaths.render("server", bean<ServerProperties>(), SERVER_PATHS) +
            PropertyPaths.render("spring.web", bean<WebProperties>(), ERROR_PATHS) +
            PropertyPaths.render("server", bean<ServerProperties>(), SERVER_TAIL_PATHS) +
            PropertyPaths.render("server.tomcat", bean<TomcatServerProperties>(), TOMCAT_PATHS)

    private fun exceptionConverters(): List<HttpMessageConverter<*>> =
        MvcBeans.exceptionHandlerResolver(
            context.getBean("handlerExceptionResolver", HandlerExceptionResolver::class.java)
        ).messageConverters

    private fun contentNegotiation(): List<String> {
        val manager = context.getBean("mvcContentNegotiationManager", ContentNegotiationManager::class.java)
        return manager.strategies.map { strategyOf(it) } + listOf(
            "file-extensions=${manager.allFileExtensions.sorted()}",
            "media-type-mappings=${manager.mediaTypeMappings.toSortedMap()}"
        )
    }

    private fun strategyOf(strategy: ContentNegotiationStrategy): String = when (strategy) {
        is ParameterContentNegotiationStrategy ->
            "strategy ParameterContentNegotiationStrategy parameter=${strategy.parameterName} " +
                "media-types=${strategy.mediaTypes.toSortedMap()}"
        is FixedContentNegotiationStrategy -> "strategy FixedContentNegotiationStrategy ${strategy.contentTypes}"
        else -> "strategy ${strategy.javaClass.simpleName}"
    }

    private fun pathMatching(): List<String> {
        val mapping = context.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping::class.java)
        return listOf(
            "uses-path-patterns=${mapping.usesPathPatterns()}",
            "case-sensitive=${mapping.patternParser?.isCaseSensitive}",
            "match-optional-trailing-separator=${matchesTrailingSeparator(mapping)}",
            "trailing-slash-match=${matchesTrailingSlash(mapping)}",
            "path-prefixes=${mapping.pathPrefixes.keys.sorted()}"
        )
    }

    private fun matchesTrailingSeparator(mapping: RequestMappingHandlerMapping): Boolean? {
        val pattern = mapping.patternParser?.parse(TRAILING_PROBE) ?: return null
        check(pattern.matches(PathContainer.parsePath(TRAILING_PROBE))) { PROBE_CONTROL_FAILED }
        return pattern.matches(PathContainer.parsePath("$TRAILING_PROBE/"))
    }

    private fun matchesTrailingSlash(mapping: RequestMappingHandlerMapping): Boolean {
        val info = RequestMappingInfo.paths(TRAILING_PROBE).options(mapping.builderConfiguration).build()
        check(info.getMatchingCondition(probeRequest(TRAILING_PROBE)) != null) { PROBE_CONTROL_FAILED }
        return info.getMatchingCondition(probeRequest("$TRAILING_PROBE/")) != null
    }

    private fun probeRequest(path: String): MockHttpServletRequest = MockHttpServletRequest("GET", path).also {
        ServletRequestPathUtils.parseAndCache(it)
        UrlPathHelper.defaultInstance.resolveAndCacheLookupPath(it)
    }

    private fun exceptionResolvers(): List<String> = context.getBeansOfType(HandlerExceptionResolver::class.java).values
        .sortedWith(AnnotationAwareOrderComparator.INSTANCE)
        .flatMap { resolver ->
            val nested = (resolver as? HandlerExceptionResolverComposite)?.exceptionResolvers.orEmpty()
            val head = "${orderOf(resolver)} ${resolver.javaClass.simpleName}"
            listOf(head) + nested.map { "  ${it.javaClass.simpleName}" }
        }

    private fun multipart(): List<String> {
        val element = bean<MultipartConfigElement>()
        return listOf(
            "config-element.max-file-size=${element.maxFileSize}",
            "config-element.max-request-size=${element.maxRequestSize}",
            "config-element.file-size-threshold=${element.fileSizeThreshold}",
            "config-element.location=${if (element.location.isNullOrEmpty()) "(없음)" else "(설정됨, 값 생략)"}",
            "resolver=${bean<MultipartResolver>().javaClass.simpleName}"
        ) + PropertyPaths.render("spring.servlet.multipart", bean<MultipartProperties>(), MULTIPART_PATHS)
    }

    private fun characterEncoding(): List<String> {
        val filter = bean<CharacterEncodingFilter>()
        return listOf(
            "encoding=${filter.encoding}",
            "force-request-encoding=${filter.isForceRequestEncoding}",
            "force-response-encoding=${filter.isForceResponseEncoding}"
        )
    }

    private fun orderOf(bean: Any): String = (bean as? Ordered)?.order?.toString() ?: "-"

    private inline fun <reified T : Any> bean(): T = context.getBean(T::class.java)

    private fun section(title: String, lines: List<String>): String = DumpSections.render(title, lines)

    private companion object {
        const val TRAILING_PROBE = "/contract-trailing-slash-probe"
        const val PROBE_CONTROL_FAILED = "뒤 슬래시 프로브의 기준 경로가 자기 자신과 맞지 않습니다"
        const val TEST_ONLY_CONVERTER_NOTE =
            "테스트 클래스패스 전용 ProjectingJackson2HttpMessageConverter·ProjectingJacksonHttpMessageConverter 제외"
        val SERVER_HEAD_PATHS = listOf("servlet.context-path")
        val ENCODING_PATHS = listOf("charset", "force", "force-request", "force-response")
        val SERVER_PATHS = listOf(
            "servlet.encoding.mapping",
            "servlet.session.timeout", "servlet.session.tracking-modes", "servlet.session.cookie.name",
            "servlet.session.cookie.domain", "servlet.session.cookie.path", "servlet.session.cookie.http-only",
            "servlet.session.cookie.secure", "servlet.session.cookie.max-age", "servlet.session.cookie.same-site",
            "servlet.session.cookie.partitioned"
        )
        val ERROR_PATHS = listOf(
            "error.path", "error.include-exception", "error.include-stacktrace", "error.include-message",
            "error.include-binding-errors", "error.include-path", "error.whitelabel.enabled"
        )
        val SERVER_TAIL_PATHS = listOf(
            "compression.enabled", "compression.mime-types", "compression.excluded-user-agents",
            "compression.min-response-size", "http2.enabled", "max-http-request-header-size",
            "forward-headers-strategy", "server-header"
        )
        val TOMCAT_PATHS = listOf(
            "uri-encoding", "max-http-form-post-size", "max-swallow-size", "max-http-response-header-size",
            "relaxed-path-chars", "relaxed-query-chars", "redirect-context-root", "use-relative-redirects",
            "remoteip.internal-proxies", "remoteip.protocol-header", "remoteip.protocol-header-https-value",
            "remoteip.host-header", "remoteip.port-header", "remoteip.remote-ip-header", "remoteip.trusted-proxies"
        )
        val MVC_PATHS = listOf(
            "servlet.path", "static-path-pattern", "webjars-path-pattern", "dispatch-options-request",
            "dispatch-trace-request", "message-codes-resolver-format", "format.date", "format.time", "format.date-time",
            "contentnegotiation.favor-parameter", "contentnegotiation.parameter-name", "contentnegotiation.media-types",
            "pathmatch.matching-strategy", "problemdetails.enabled"
        )
        val WEB_PATHS = listOf("locale", "locale-resolver", "resources.add-mappings", "resources.static-locations")
        val MULTIPART_PATHS = listOf(
            "enabled", "max-file-size", "max-request-size", "file-size-threshold", "resolve-lazily",
            "strict-servlet-compliance"
        )
        val DATA_WEB_PATHS = listOf(
            "pageable.page-parameter", "pageable.size-parameter", "pageable.one-indexed-parameters", "pageable.prefix",
            "pageable.qualifier-delimiter", "pageable.default-page-size", "pageable.max-page-size",
            "pageable.serialization-mode", "sort.sort-parameter"
        )
    }
}
