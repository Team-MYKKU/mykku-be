package com.example.mykku.util

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** 테스트가 직접 옮기는 시계. 읽을 때마다 같은 값을 주고, set·advance로만 바뀐다. 시간대는 JVM 기본값이다. */
class MutableClock(private var current: Instant = Instant.now()) : Clock() {

    override fun getZone(): ZoneId = ZoneId.systemDefault()

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant = current

    fun set(dateTime: LocalDateTime) {
        current = dateTime.atZone(zone).toInstant()
    }

    fun advance(duration: Duration) {
        current = current.plus(duration)
    }

    fun reset() {
        current = Instant.now()
    }

    companion object {
        /** JVM 기본 시간대에서 dateTime을 가리키는 고정 시계. LocalDateTime.now(clock)이 dateTime을 그대로 돌려준다. */
        fun fixedAt(dateTime: LocalDateTime): Clock =
            fixed(dateTime.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault())
    }
}
