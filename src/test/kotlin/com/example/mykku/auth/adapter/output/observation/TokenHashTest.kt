package com.example.mykku.auth.adapter.output.observation

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("토큰 해시 - 토큰 원문 대신 SHA-256 소문자 hex만 남긴다 (SEC-09 ③)")
class TokenHashTest {

    @Test
    fun `SHA-256 표준 시험 벡터와 같은 소문자 hex 64자다`() {
        assertThat(TokenHash.of("abc")).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
    }
}
