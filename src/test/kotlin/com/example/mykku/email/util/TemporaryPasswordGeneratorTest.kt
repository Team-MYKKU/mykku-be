package com.example.mykku.email.util

import com.example.mykku.common.domain.PasswordPolicy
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

    @Test
    fun `임시 비밀번호는 모두 가입·재설정·변경 비밀번호 정규식을 통과하고 특수문자는 기존 집합에서 '^'만 뺀 7자에서 나온다`() {
        val specials = mutableSetOf<Char>()
        repeat(SAMPLES) {
            val password = TemporaryPasswordGenerator.generate()

            assertThat(EMAIL_AUTH_REGEX.matches(password)).`as`(password).isTrue()
            assertThat(CHANGE_REGEX.matches(password)).`as`(password).isTrue()
            specials += password.filter { it in LEGACY_SPECIAL_CHARS }.toList()
        }

        assertThat(specials).containsExactlyInAnyOrderElementsOf(SPECIAL_CHARS.toList())
    }

    private fun countOf(password: String, source: String): Int = password.count { it in source }

    private companion object {
        const val SAMPLES = 20_000
        const val LENGTH = 10
        const val UPPERCASE = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        const val LOWERCASE = "abcdefghijklmnopqrstuvwxyz"
        const val DIGITS = "0123456789"
        const val LEGACY_SPECIAL_CHARS = "!@#$%^&*"
        const val SPECIAL_CHARS = "!@#$%&*"
        val EMAIL_AUTH_REGEX = Regex(PasswordPolicy.EMAIL_AUTH_REGEX)
        val CHANGE_REGEX = Regex(PasswordPolicy.CHANGE_REGEX)
    }
}
