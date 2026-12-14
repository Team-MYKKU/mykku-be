package com.example.mykku.util

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 테스트가 직접 옮기는 시계. 읽을 때마다 같은 값을 주고, set·advance로만 바뀐다. 기본 시간대는 JVM 기본값이다.
 * withZone은 같은 순간을 공유하면서 요청한 시간대로 보는 시계를 돌려준다.
 */
class MutableClock private constructor(
    private val state: State,
    private val zone: ZoneId
) : Clock() {

    constructor(start: Instant = Instant.now()) : this(State(start), ZoneId.systemDefault())

    private class State(var current: Instant)

    override fun getZone(): ZoneId = zone

    override fun withZone(zone: ZoneId): Clock = MutableClock(state, zone)

    override fun instant(): Instant = state.current

    fun set(dateTime: LocalDateTime) {
        state.current = dateTime.atZone(zone).toInstant()
    }

    fun advance(duration: Duration) {
        state.current = state.current.plus(duration)
    }

    fun reset() {
        state.current = Instant.now()
    }

    companion object {
        /** JVM 기본 시간대에서 dateTime을 가리키는 고정 시계. LocalDateTime.now(clock)이 dateTime을 그대로 돌려준다. */
        fun fixedAt(dateTime: LocalDateTime): Clock =
            fixed(dateTime.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault())
    }
}
