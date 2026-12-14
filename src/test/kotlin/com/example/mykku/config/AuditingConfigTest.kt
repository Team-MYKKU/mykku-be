package com.example.mykku.config

import com.example.mykku.util.MutableClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.LocalDateTime

@DisplayName("JPA 감사 시각 공급자")
class AuditingConfigTest {

    @Test
    @DisplayName("호출마다 LocalDateTime.now(clock)을 절삭 없이(ns까지) 그대로 돌려준다")
    fun `시계 값을 그대로 돌려준다`() {
        val clock = MutableClock().also { it.set(LocalDateTime.of(2030, 1, 2, 3, 4, 5, 123_456_789)) }
        val provider = AuditingConfig().auditingDateTimeProvider(clock)

        val first = provider.now.get()
        clock.advance(Duration.ofNanos(1))
        val second = provider.now.get()

        assertThat(first).isEqualTo(LocalDateTime.of(2030, 1, 2, 3, 4, 5, 123_456_789))
        assertThat(second).isEqualTo(LocalDateTime.of(2030, 1, 2, 3, 4, 5, 123_456_790))
    }
}
