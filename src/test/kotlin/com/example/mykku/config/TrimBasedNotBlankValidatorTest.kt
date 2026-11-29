package com.example.mykku.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("trim 기반 NotBlank 검증기 단위 테스트 (Hibernate Validator 8 판정, bito 승인 U4-7)")
class TrimBasedNotBlankValidatorTest {

    private val validator = TrimBasedNotBlankValidator()

    @Test
    fun `null과 빈 문자열은 blank다`() {
        assertThat(validator.isValid(null, null)).isFalse()
        assertThat(validator.isValid("", null)).isFalse()
    }

    @Test
    fun `U+0020 이하 문자 하나로 된 값은 모두 blank다`() {
        val notBlank = (0x0000..0x0020).filter { validator.isValid(it.toChar().toString(), null) }

        assertThat(notBlank).isEmpty()
    }

    @Test
    fun `U+0020보다 큰 문자 하나로 된 값은 모두 blank가 아니다`() {
        val blank = (0x0021..0xFFFF).filterNot { validator.isValid(it.toChar().toString(), null) }

        assertThat(blank).isEmpty()
    }

    @Test
    fun `앞뒤의 U+0020 이하 문자는 무시하고 안쪽 문자로 판정한다`() {
        assertThat(validator.isValid(" \t\u0000\u3000\n ", null)).isTrue()
        assertThat(validator.isValid(" \t\u0000\u001F\n ", null)).isFalse()
    }
}
