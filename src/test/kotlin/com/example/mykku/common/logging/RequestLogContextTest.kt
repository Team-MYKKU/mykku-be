package com.example.mykku.common.logging

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Named.named
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

@DisplayName("요청 ID 로그 표시값 - 허용 문자 1~64자는 그대로, 그 밖은 밑줄로 바꿔 64자로 자르고 빈 값은 하이픈")
class RequestLogContextTest {

    @ParameterizedTest(name = "{0}")
    @MethodSource("displayCases")
    fun `로그에 남길 요청 ID 표시값을 만든다`(raw: String, expected: String) {
        assertThat(RequestLogContext.displayRequestId(raw)).isEqualTo(expected)
    }

    companion object {
        private const val UUID = "3f2504e0-4f89-41d3-9a0c-0305e82c3301"

        @JvmStatic
        fun displayCases(): List<Arguments> = listOf(
            displayCase("생성값 8자리 16진수는 그대로", "0a1b2c3d", "0a1b2c3d"),
            displayCase("허용 문자(영숫자 . _ : -)만 쓰면 그대로", "Req.ID_09:x-Y", "Req.ID_09:x-Y"),
            displayCase("UUID는 그대로", UUID, UUID),
            displayCase("허용 문자 64자는 그대로", "a".repeat(64), "a".repeat(64)),
            displayCase("허용 문자 65자는 64자로 자른다", "b".repeat(65), "b".repeat(64)),
            displayCase("ASCII 100자는 64자로 자른다", "r".repeat(100), "r".repeat(64)),
            displayCase("빈 값은 하이픈", "", "-"),
            displayCase("공백 하나는 밑줄", " ", "_"),
            displayCase("공백은 밑줄로 바꾼다", "abc def", "abc_def"),
            displayCase("공백·슬래시는 밑줄로 바꾼다", "a b/c", "a_b_c"),
            displayCase("로그 구분자 대괄호·세로선도 밑줄로 바꾼다", "[abc|def]", "_abc_def_"),
            displayCase("탭은 밑줄로 바꾼다", "a\tb", "a_b"),
            displayCase("한글은 글자마다 밑줄로 바꾼다", "요청-아이디", "__-___"),
            displayCase("바꾼 뒤 64자를 넘으면 자른다", "ab ".repeat(30), "ab_".repeat(21) + "a")
        )

        private fun displayCase(label: String, raw: String, expected: String): Arguments =
            Arguments.of(named(label, raw), expected)
    }
}
