package com.example.mykku.auth.adapter.output.oauth.client

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Instant

@DisplayName("RetiredAppleKeys - JWKS에서 빠진 kid의 처음 빠진 시각을 캐시에 있는 kid로만 기록한다 (SEC-17)")
class RetiredAppleKeysTest {

    private val retired = RetiredAppleKeys()

    @Test
    fun `캐시에 있지만 JWKS에 없는 kid는 처음 빠진 시각을 기록하고 계속 빠져 있어도 시각을 바꾸지 않는다`() {
        retired.record(setOf("k2"), setOf("k1", "k2"), T0)
        retired.record(setOf("k2"), setOf("k1", "k2"), T1)

        assertThat(retired.missingSince("k1")).isEqualTo(T0)
        assertThat(retired.missingSince("k2")).isNull()
    }

    @Test
    fun `JWKS에 다시 나온 kid는 기록을 지운다`() {
        retired.record(setOf("k2"), setOf("k1", "k2"), T0)
        retired.record(setOf("k1", "k2"), setOf("k1", "k2"), T1)

        assertThat(retired.missingSince("k1")).isNull()
        assertThat(retired.size()).isZero()
    }

    @Test
    fun `기록은 캐시에 있는 kid로만 묶이고 캐시에서 사라진 kid의 기록은 다음 기록 때 지운다`() {
        retired.record(setOf("k3"), setOf("k1", "k2", "k3"), T0)
        retired.record(setOf("k3"), setOf("k3"), T1)

        assertThat(retired.size()).isZero()
        assertThat(retired.missingSince("k1")).isNull()
    }

    private companion object {
        val T0: Instant = Instant.parse("2026-11-01T00:00:00Z")
        val T1: Instant = Instant.parse("2026-11-02T00:00:00Z")
    }
}
