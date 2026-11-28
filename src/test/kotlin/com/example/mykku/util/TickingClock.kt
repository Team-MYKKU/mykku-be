package com.example.mykku.util

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class TickingClock(private var next: Instant) : Clock() {
    var reads = 0
        private set

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant {
        reads++
        return next.also { next = it.plusMillis(1) }
    }
}
