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
    fun `Redis를 기다리지 않은 동안에는 시간이 지나도 예산이 줄지 않는다`() {
        val budget = RedisCallBudget.of(ONE_SECOND)

        await().pollDelay(Duration.ofMillis(50)).atMost(Duration.ofSeconds(2)).until { true }

        assertThat(budget.remaining()).isEqualTo(ONE_SECOND)
    }

    @Test
    fun `기다린 시간을 쓸 때마다 그만큼 줄고 다 쓰면 0이며 음수가 되지 않는다`() {
        val budget = RedisCallBudget.of(ONE_SECOND)

        budget.spend(Duration.ofMillis(300))
        assertThat(budget.remaining()).isEqualTo(Duration.ofMillis(700))

        budget.spend(Duration.ofMillis(900))
        assertThat(budget.remaining()).isZero()
    }

    @Test
    fun `음수 대기 시간은 예산을 늘리지 않는다`() {
        val budget = RedisCallBudget.of(ONE_SECOND)

        budget.spend(Duration.ofSeconds(-5))

        assertThat(budget.remaining()).isEqualTo(ONE_SECOND)
    }

    @Test
    fun `0이나 음수 예산은 처음부터 다 쓴 예산이다`() {
        assertThat(RedisCallBudget.of(Duration.ZERO).remaining()).isZero()
        assertThat(RedisCallBudget.of(Duration.ofSeconds(-5)).remaining()).isZero()
    }

    @Test
    fun `지나치게 큰 예산은 10초로 줄여 요청이 오래 묶이지 않게 한다`() {
        val remaining = RedisCallBudget.of(Duration.ofDays(400_000)).remaining()

        assertThat(remaining).isEqualTo(RedisCallBudget.MAX_TOTAL)
    }

    private companion object {
        val ONE_SECOND: Duration = Duration.ofSeconds(1)
    }
}
