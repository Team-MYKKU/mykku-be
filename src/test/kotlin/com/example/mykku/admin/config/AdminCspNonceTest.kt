package com.example.mykku.admin.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.util.Base64

@DisplayName("어드민 화면 CSP nonce")
class AdminCspNonceTest {

    private val nonce = AdminCspNonce()

    @Test
    @DisplayName("nonce는 16바이트 난수를 패딩 없는 base64url 22자로 낸 값이라 CSP nonce 문법에 맞는다 (SEC-16)")
    fun `next - 16바이트 base64url 22자`() {
        val value = nonce.next()

        assertThat(value).matches("[A-Za-z0-9_-]{22}")
        assertThat(Base64.getUrlDecoder().decode(value)).hasSize(16)
    }

    @Test
    @DisplayName("부를 때마다 다른 값을 낸다 (SEC-16)")
    fun `next - 부를 때마다 새 값`() {
        val values = (1..2000).map { nonce.next() }
        val decodedBytes = values.flatMap { Base64.getUrlDecoder().decode(it).toList() }

        assertThat(values).doesNotHaveDuplicates()
        assertThat(decodedBytes.distinct()).hasSizeGreaterThan(200)
    }
}
