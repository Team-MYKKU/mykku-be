package com.example.mykku.common.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder

@DisplayName("비밀번호 바이트 상한 - UTF-8 72바이트를 넘는지 BCrypt 인코더와 같은 기준으로 본다 (BUG-16)")
class PasswordMaxBytesTest {

    private val encoder = BCryptPasswordEncoder()

    @Test
    fun `상한은 72바이트다`() {
        assertThat(PasswordPolicy.MAX_BYTES).isEqualTo(72)
    }

    @ParameterizedTest(name = "{0}바이트")
    @ValueSource(ints = [0, 1, 71, 72])
    fun `72바이트 이하는 넘지 않고 인코더도 받는다`(bytes: Int) {
        val password = "a".repeat(bytes)

        assertThat(PasswordPolicy.exceedsMaxBytes(password)).isFalse()
        encoder.encode(password)
    }

    @ParameterizedTest(name = "{0}바이트")
    @ValueSource(ints = [73, 74, 1000])
    fun `72바이트를 넘으면 넘는다고 보고 인코더는 예외를 던진다`(bytes: Int) {
        val password = "a".repeat(bytes)

        assertThat(PasswordPolicy.exceedsMaxBytes(password)).isTrue()
        assertThrows<IllegalArgumentException> { encoder.encode(password) }
    }

    @Test
    fun `글자 수가 아니라 UTF-8 바이트로 센다`() {
        val exactly72 = "가".repeat(24)
        val over72 = "가".repeat(24) + "a"

        assertThat(PasswordPolicy.exceedsMaxBytes(exactly72)).isFalse()
        assertThat(PasswordPolicy.exceedsMaxBytes(over72)).isTrue()
        encoder.encode(exactly72)
        assertThrows<IllegalArgumentException> { encoder.encode(over72) }
    }
}
