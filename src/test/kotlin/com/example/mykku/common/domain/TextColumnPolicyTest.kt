package com.example.mykku.common.domain

import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.TextTooLongException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("TEXT 칸 바이트 상한 - 끝 공백 문자를 뺀 UTF-8이 65535바이트를 넘는지 MySQL strict 모드와 같은 기준으로 본다 (READ-01)")
class TextColumnPolicyTest {

    @Test
    fun `상한은 MySQL TEXT와 같은 65535바이트다`() {
        assertThat(TextColumnPolicy.MAX_BYTES).isEqualTo(65_535)
    }

    @Test
    fun `null과 빈 값과 딱 65535바이트는 넘지 않는다`() {
        listOf(null, "", "a".repeat(MAX), "가".repeat(MAX / 3), "😀".repeat(16_383) + "aaa").forEach {
            assertThat(TextColumnPolicy.exceedsMaxBytes(it)).`as`(it?.length.toString()).isFalse()
        }
    }

    @Test
    fun `글자 수가 아니라 UTF-8 바이트로 센다`() {
        listOf("a".repeat(MAX + 1), "가".repeat(MAX / 3) + "a", "😀".repeat(16_383) + "aaaa", "a".repeat(MAX - 2) + "가")
            .forEach { assertThat(TextColumnPolicy.exceedsMaxBytes(it)).`as`(it.length.toString()).isTrue() }
    }

    @ParameterizedTest(name = "U+{0}")
    @ValueSource(strings = ["0020", "0009", "000A", "000B", "000C", "000D"])
    fun `65535바이트를 넘는 부분이 MySQL이 잘라 저장하는 끝 공백 문자뿐이면 넘지 않는다`(hex: String) {
        val blank = hex.toInt(16).toChar().toString()

        assertThat(TextColumnPolicy.exceedsMaxBytes("가".repeat(MAX / 3) + blank.repeat(3))).isFalse()
        assertThat(TextColumnPolicy.exceedsMaxBytes(blank.repeat(MAX * 2))).isFalse()
    }

    @ParameterizedTest(name = "U+{0}")
    @ValueSource(strings = ["00A0", "3000", "0000", "001C", "0085", "2028", "FEFF"])
    fun `65535바이트를 넘는 부분에 MySQL이 공백으로 보지 않는 문자가 있으면 넘는다`(hex: String) {
        val other = hex.toInt(16).toChar().toString()

        assertThat(TextColumnPolicy.exceedsMaxBytes("가".repeat(MAX / 3) + other)).isTrue()
        assertThat(TextColumnPolicy.exceedsMaxBytes("가".repeat(MAX / 3) + other + " ")).isTrue()
    }

    @Test
    fun `넘는 부분 앞쪽의 공백 문자는 빼지 않는다`() {
        assertThat(TextColumnPolicy.exceedsMaxBytes("a".repeat(MAX - 1) + " b")).isTrue()
        assertThat(TextColumnPolicy.exceedsMaxBytes(" ".repeat(MAX) + "a")).isTrue()
    }

    @Test
    fun `상한을 넘으면 라벨을 넣은 길이 메시지의 C101 예외를 던지고 넘지 않으면 던지지 않는다`() {
        val exception = assertThrows<TextTooLongException> {
            TextColumnPolicy.requireWithinMaxBytes("a".repeat(MAX + 1), "설명")
        }

        assertThat(exception.errorCode).isEqualTo(CommonErrorCode.INVALID_INPUT)
        assertThat(exception.responseMessage).isEqualTo("설명은 UTF-8 65535바이트 이하여야 합니다")
        assertDoesNotThrow { TextColumnPolicy.requireWithinMaxBytes("a".repeat(MAX) + " ", "설명") }
        assertDoesNotThrow { TextColumnPolicy.requireWithinMaxBytes(null, "설명") }
    }

    private companion object {
        const val MAX = 65_535
    }
}
