package com.example.mykku.email.util

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

@DisplayName("한도 카운터용 이메일 정규화 - trim, 소문자(Locale.ROOT), NFKD, 결합 문자 제거")
class EmailNormalizerTest {

    @ParameterizedTest(name = "{2}")
    @MethodSource("cases")
    fun `정규화 결과`(input: String, expected: String, description: String) {
        assertThat(EmailNormalizer.normalize(input)).`as`(description).isEqualTo(expected)
    }

    @Test
    fun `대소문자·악센트·조합형 표기만 다른 주소는 같은 값이 되고 다른 주소는 다른 값이다`() {
        val variants = listOf(
            "emile@example.com",
            "EMILE@Example.COM",
            "\u00C9mile@example.com",
            "E\u0301mile@example.com"
        )

        assertThat(variants.map(EmailNormalizer::normalize).toSet()).containsExactly("emile@example.com")
        assertThat(EmailNormalizer.normalize("emilie@example.com")).isNotEqualTo("emile@example.com")
    }

    @Test
    fun `대문자 I는 터키어 규칙이 아니라 Locale ROOT로 소문자가 된다`() {
        assertThat(EmailNormalizer.normalize("INFO@EXAMPLE.COM")).isEqualTo("info@example.com")
    }

    companion object {
        @JvmStatic
        fun cases(): List<Arguments> = listOf(
            Arguments.of("  User@Example.COM \t", "user@example.com", "앞뒤 공백 제거와 소문자"),
            Arguments.of("\u00C9mile@Exemple.fr", "emile@exemple.fr", "완성형 악센트 제거"),
            Arguments.of("E\u0301mile@exemple.fr", "emile@exemple.fr", "결합 악센트 제거"),
            Arguments.of("M\u00FCller@example.com", "muller@example.com", "움라우트 제거"),
            Arguments.of("\uFF55\uFF53\uFF45\uFF52@example.com", "user@example.com", "전각 문자 호환 분해"),
            Arguments.of("\uFB01le@example.com", "file@example.com", "합자 호환 분해"),
            Arguments.of("Stra\u00DFe@example.com", "stra\u00DFe@example.com", "ß는 분해되지 않아 그대로"),
            Arguments.of("\uD55C@example.com", "\u1112\u1161\u11AB@example.com", "한글 음절은 자모로 분해되고 지워지지 않음")
        )
    }
}
