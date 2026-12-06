package com.example.mykku.common.util

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

@DisplayName("blankToNull - takeIf { it.isNotBlank() }와 같은 뜻(trim 없음, Kotlin isBlank 기준) (MAINT-03)")
class BlankToNullTest {

    @ParameterizedTest(name = "[{0}] -> {1}")
    @MethodSource("cases")
    fun `null이거나 Kotlin isBlank면 null이고 아니면 받은 값을 앞뒤 공백까지 그대로 돌려준다`(input: String?, expected: String?) {
        assertThat(input.blankToNull()).isEqualTo(expected)
    }

    @ParameterizedTest(name = "[{0}]")
    @MethodSource("cases")
    fun `모든 입력에서 바꾸기 전 식인 takeIf isNotBlank와 결과가 같다`(input: String?, expected: String?) {
        assertThat(input.blankToNull()).isEqualTo(input?.takeIf { it.isNotBlank() })
    }

    @Test
    fun `공백이 아닌 값은 같은 객체를 그대로 돌려준다`() {
        val value = " a "

        assertThat(value.blankToNull()).isSameAs(value)
    }

    companion object {
        @JvmStatic
        fun cases(): List<Arguments> = listOf(
            Arguments.of(null, null),
            Arguments.of("", null),
            Arguments.of("  ", null),
            Arguments.of("\t", null),
            Arguments.of("\n", null),
            Arguments.of("\u00A0", null),
            Arguments.of("\u3000", null),
            Arguments.of(" a ", " a "),
            Arguments.of("\t값\n", "\t값\n"),
            Arguments.of("a", "a")
        )
    }
}
