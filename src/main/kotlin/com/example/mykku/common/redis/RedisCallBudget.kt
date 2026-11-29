package com.example.mykku.common.redis

import java.time.Duration

class RedisCallBudget private constructor(private val deadlineNanos: Long) {

    fun remaining(): Duration = Duration.ofNanos((deadlineNanos - System.nanoTime()).coerceAtLeast(0))

    companion object {
        val MAX_TOTAL: Duration = Duration.ofSeconds(10)

        fun of(total: Duration): RedisCallBudget {
            val bounded = total.coerceIn(Duration.ZERO, MAX_TOTAL)
            return RedisCallBudget(System.nanoTime() + bounded.toNanos())
        }
    }
}
