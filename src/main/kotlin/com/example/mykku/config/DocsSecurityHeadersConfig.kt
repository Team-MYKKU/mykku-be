package com.example.mykku.config

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.Ordered
import org.springframework.web.filter.OncePerRequestFilter

/**
 * API 문서(/docs, /docs 아래 경로) 응답에만 nosniff와 프레임 차단 헤더를 붙인다.
 * /api·/admin·/actuator 아래 응답 헤더는 바꾸지 않는다. 서블릿 URL 패턴(URL_PATTERNS)은 /docs 자체와 그 아래를
 * 모두 잡고 /docsx 같은 경로는 잡지 않는다.
 */
@Configuration
class DocsSecurityHeadersConfig {

    @Bean
    fun docsSecurityHeadersFilter(): FilterRegistrationBean<DocsSecurityHeadersFilter> =
        FilterRegistrationBean(DocsSecurityHeadersFilter()).apply {
            setName(FILTER_NAME)
            addUrlPatterns(*URL_PATTERNS)
            // 요청 본문을 읽는 필터(FormContentFilter 등)가 거절해도 헤더가 붙도록 인코딩 필터 바로 뒤에 둔다
            order = ORDER
        }

    companion object {
        const val FILTER_NAME = "docsSecurityHeadersFilter"
        val URL_PATTERNS = arrayOf("/docs", "/docs/*")
        const val ORDER = Ordered.HIGHEST_PRECEDENCE + 1
    }
}

class DocsSecurityHeadersFilter : OncePerRequestFilter() {

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        response.setHeader(CONTENT_TYPE_OPTIONS, NOSNIFF)
        response.setHeader(FRAME_OPTIONS, DENY)
        filterChain.doFilter(request, response)
    }

    companion object {
        const val CONTENT_TYPE_OPTIONS = "X-Content-Type-Options"
        const val NOSNIFF = "nosniff"
        const val FRAME_OPTIONS = "X-Frame-Options"
        const val DENY = "DENY"
    }
}
