package com.example.mykku.util

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class TickingClock(private var next: Instant, private val step: Duration = Duration.ofMillis(1)) : Clock() {
    var reads = 0
        private set

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant {
        reads++
        return next.also { next = it.plus(step) }
    }
}
