package com.example.mykku.util

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class CallGate {

    private val first = AtomicBoolean(true)
    private val arrived = CountDownLatch(1)
    private val released = CountDownLatch(1)

    fun holdFirstCall() {
        if (!first.compareAndSet(true, false)) {
            return
        }
        arrived.countDown()
        released.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    fun awaitArrival() {
        check(arrived.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) { "붙잡을 호출이 ${TIMEOUT_SECONDS}초 안에 오지 않았습니다" }
    }

    fun release() {
        released.countDown()
    }

    private companion object {
        const val TIMEOUT_SECONDS = 20L
    }
}
