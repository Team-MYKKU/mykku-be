package com.example.mykku.email.util

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("로그용 이메일 마스킹 - 로컬 파트 첫 글자와 도메인만 남긴다")
class EmailMaskingTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(
        "alice@example.com, a***@example.com",
        "a@example.com, a***@example.com",
        "@example.com, ***@example.com",
        "not-an-email, ***",
        "\"quoted@local\"@example.com, \"***@example.com",
        "Victim.Name+tag@Example.COM, V***@Example.COM"
    )
    fun `마스킹 결과`(email: String, masked: String) {
        assertThat(EmailMasking.mask(email)).isEqualTo(masked)
    }

    @Test
    fun `로컬 파트 첫 글자가 보조 평면 문자여도 반쪽 서로게이트를 남기지 않는다`() {
        assertThat(EmailMasking.mask("\uD83D\uDE00smile@example.com")).isEqualTo("\uD83D\uDE00***@example.com")
    }

    @ParameterizedTest(name = "U+{0}")
    @CsvSource("0085", "2028", "2029", "202E", "200B", "0007")
    fun `남기는 첫 글자가 제어·서식·줄 구분 문자면 밑줄로 바꿔 로그 줄을 깨거나 방향을 바꾸지 않는다`(hex: String) {
        val email = String(Character.toChars(hex.toInt(16))) + "victim@example.com"

        assertThat(EmailMasking.mask(email)).isEqualTo("_***@example.com")
    }

    @Test
    fun `마스킹 결과에는 첫 글자 뒤의 로컬 파트가 없다`() {
        assertThat(EmailMasking.mask("secret-local-part@example.com")).doesNotContain("ecret", "local", "part")
    }
}
