package com.example.mykku.common.web

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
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

    @ParameterizedTest(name = "U+{0}")
    @ValueSource(
        strings = [
            "0000", "0009", "000A", "000D", "001B", "007F", "0085", "009B",
            "200B", "200E", "202E", "2066", "FEFF", "2028", "2029"
        ]
    )
    fun `User-Agent의 ASCII·C1 제어 문자, 서식 문자, 줄·문단 구분 문자는 밑줄로 바꾼다`(codePoint: String) {
        val character = String(Character.toChars(codePoint.toInt(16)))
        bind(MockHttpServletRequest().apply { addHeader("User-Agent", "app/1.0${character}X-Injected") })

        assertThat(CurrentRequestHeaders.userAgent()).isEqualTo("app/1.0_X-Injected")
    }

    @Test
    fun `User-Agent의 보통 글자·공백·한글·이모지는 그대로 두고 200자까지만 남긴다`() {
        val readable = "MyKKU/2.4.0 (iPhone; iOS 18.1; 한국어) 😀"
        bind(MockHttpServletRequest().apply { addHeader("User-Agent", readable) })
        assertThat(CurrentRequestHeaders.userAgent()).isEqualTo(readable)

        bind(MockHttpServletRequest().apply { addHeader("User-Agent", "app/1.0\tx" + "a".repeat(300)) })
        assertThat(CurrentRequestHeaders.userAgent()).hasSize(200).startsWith("app/1.0_x")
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
