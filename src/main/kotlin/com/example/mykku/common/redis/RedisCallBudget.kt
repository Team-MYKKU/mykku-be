package com.example.mykku.common.redis

import java.time.Duration
import java.util.concurrent.atomic.AtomicLong

class RedisCallBudget private constructor(total: Duration) {

    private val remainingNanos = AtomicLong(total.toNanos())

    fun remaining(): Duration = Duration.ofNanos(remainingNanos.get().coerceAtLeast(0))

    fun spend(waited: Duration) {
        remainingNanos.addAndGet(-waited.toNanos().coerceAtLeast(0))
    }

    companion object {
        val MAX_TOTAL: Duration = Duration.ofSeconds(10)

        fun of(total: Duration): RedisCallBudget = RedisCallBudget(total.coerceIn(Duration.ZERO, MAX_TOTAL))
    }
}
