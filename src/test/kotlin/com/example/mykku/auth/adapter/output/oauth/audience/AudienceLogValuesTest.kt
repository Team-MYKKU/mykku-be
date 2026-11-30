package com.example.mykku.auth.adapter.output.oauth.audience

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("OAuth 발급 대상 로그 값 - 제어·서식·줄 구분 문자를 밑줄로 바꾸고 200자로 자른다 (SEC-02)")
class AudienceLogValuesTest {

    @ParameterizedTest(name = "U+{0}")
    @ValueSource(
        strings = [
            "0000", "0009", "000A", "000D", "001B", "007F", "0085", "009B",
            "200B", "200E", "202E", "2066", "FEFF", "2028", "2029"
        ]
    )
    fun `ASCII·C1 제어 문자, 서식 문자, 줄·문단 구분 문자는 밑줄로 바꾼다`(codePoint: String) {
        val character = String(Character.toChars(codePoint.toInt(16)))

        assertThat(AudienceLogValues.safe("MyKKU${character}X-Injected")).isEqualTo("MyKKU_X-Injected")
    }

    @Test
    fun `보통 글자·공백·한글·이모지는 그대로 두고 200자로 자르며 null은 -로 남긴다`() {
        val userAgent = "MyKKU/2.4.0 (iPhone; iOS 18.1; 한국어) 😀"

        assertThat(AudienceLogValues.safe(userAgent)).isEqualTo(userAgent)
        assertThat(AudienceLogValues.safe("a".repeat(250))).hasSize(200)
        assertThat(AudienceLogValues.safe(null)).isEqualTo("-")
    }
}
