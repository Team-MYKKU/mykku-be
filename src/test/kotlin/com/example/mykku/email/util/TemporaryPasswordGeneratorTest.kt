package com.example.mykku.email.util

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("임시 비밀번호 생성기 대량 생성 속성 (MAINT-30)")
class TemporaryPasswordGeneratorTest {

    @Test
    fun `현재 동작 - 임시 비밀번호는 10자이고 대문자 2·소문자 4·숫자 2·특수문자 2개이며 모든 문자가 기존 생성 문자 집합 안이다`() {
        repeat(SAMPLES) {
            val password = TemporaryPasswordGenerator.generate()

            assertThat(password).hasSize(LENGTH)
            assertThat(countOf(password, UPPERCASE)).`as`(password).isEqualTo(2)
            assertThat(countOf(password, LOWERCASE)).`as`(password).isEqualTo(4)
            assertThat(countOf(password, DIGITS)).`as`(password).isEqualTo(2)
            assertThat(countOf(password, LEGACY_SPECIAL_CHARS)).`as`(password).isEqualTo(2)
        }
    }

    private fun countOf(password: String, source: String): Int = password.count { it in source }

    private companion object {
        const val SAMPLES = 20_000
        const val LENGTH = 10
        const val UPPERCASE = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        const val LOWERCASE = "abcdefghijklmnopqrstuvwxyz"
        const val DIGITS = "0123456789"
        const val LEGACY_SPECIAL_CHARS = "!@#$%^&*"
    }
}
