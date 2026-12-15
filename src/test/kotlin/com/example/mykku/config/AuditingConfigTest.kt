package com.example.mykku.config

import com.example.mykku.util.MutableClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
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

    @Test
    @DisplayName("테스트 시계의 withZone은 같은 순간을 요청한 시간대로 본다")
    fun `MutableClock withZone`() {
        val clock = MutableClock(Instant.parse("2030-01-01T00:00:00Z"))
        val utc = clock.withZone(ZoneOffset.UTC)

        clock.advance(Duration.ofHours(1))

        assertThat(LocalDateTime.now(utc)).isEqualTo(LocalDateTime.of(2030, 1, 1, 1, 0))
        assertThat(utc.instant()).isEqualTo(clock.instant())
    }
}
