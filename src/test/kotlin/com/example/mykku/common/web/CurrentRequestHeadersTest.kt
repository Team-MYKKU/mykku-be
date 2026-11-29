package com.example.mykku.common.web

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes

@DisplayName("현재 요청 헤더 - 핸들러 인자 없이 요청 컨텍스트에서 User-Agent와 Bearer 토큰을 읽는다 (SEC-06·SEC-09)")
class CurrentRequestHeadersTest {

    @AfterEach
    fun clearRequest() {
        RequestContextHolder.resetRequestAttributes()
    }

    @Test
    fun `요청 컨텍스트가 없으면 User-Agent는 하이픈이고 Bearer 토큰은 없다`() {
        assertThat(CurrentRequestHeaders.userAgent()).isEqualTo("-")
        assertThat(CurrentRequestHeaders.bearerToken()).isNull()
    }

    @Test
    fun `User-Agent는 제어 문자를 물음표로 바꾸고 200자까지만 남긴다`() {
        bind(MockHttpServletRequest().apply { addHeader("User-Agent", "app/1.0\tx" + "a".repeat(300)) })

        assertThat(CurrentRequestHeaders.userAgent()).hasSize(200).startsWith("app/1.0?x")
    }

    @Test
    fun `Bearer 접두어가 있을 때만 토큰을 꺼낸다`() {
        bind(MockHttpServletRequest().apply { addHeader("Authorization", "Bearer token-1") })
        assertThat(CurrentRequestHeaders.bearerToken()).isEqualTo("token-1")

        bind(MockHttpServletRequest().apply { addHeader("Authorization", "Basic abc") })
        assertThat(CurrentRequestHeaders.bearerToken()).isNull()
    }

    private fun bind(request: MockHttpServletRequest) {
        RequestContextHolder.setRequestAttributes(ServletRequestAttributes(request))
    }
}
