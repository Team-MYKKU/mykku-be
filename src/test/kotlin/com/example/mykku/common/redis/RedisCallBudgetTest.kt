package com.example.mykku.common.redis

import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Duration

@DisplayName("요청당 한도용 Redis 대기 예산")
class RedisCallBudgetTest {

    @Test
    fun `새 예산의 남은 시간은 0보다 크고 전체 예산 이하다`() {
        val remaining = RedisCallBudget.of(ONE_SECOND).remaining()

        assertThat(remaining).isPositive().isLessThanOrEqualTo(ONE_SECOND)
    }

    @Test
    fun `마감 시각이 지나면 남은 시간은 0이고 음수가 되지 않는다`() {
        val budget = RedisCallBudget.of(Duration.ofMillis(50))

        await().atMost(Duration.ofSeconds(2)).until { budget.remaining().isZero }

        assertThat(budget.remaining()).isZero()
    }

    @Test
    fun `0이나 음수 예산은 처음부터 다 쓴 예산이다`() {
        assertThat(RedisCallBudget.of(Duration.ZERO).remaining()).isZero()
        assertThat(RedisCallBudget.of(Duration.ofSeconds(-5)).remaining()).isZero()
    }

    @Test
    fun `지나치게 큰 예산은 10초로 줄여 요청이 오래 묶이지 않게 한다`() {
        val remaining = RedisCallBudget.of(Duration.ofDays(400_000)).remaining()

        assertThat(remaining).isPositive().isLessThanOrEqualTo(RedisCallBudget.MAX_TOTAL)
    }

    private companion object {
        val ONE_SECOND: Duration = Duration.ofSeconds(1)
    }
}
