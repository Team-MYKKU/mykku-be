package com.example.mykku.admin.config

import java.time.Clock
import java.time.Duration

class AdminLoginLanes(private val clock: Clock) {

    private val lanes = HashMap<String, Lane>()
    private var waitingTotal = 0
    private var lastPrune = Long.MIN_VALUE

    @Synchronized
    fun reserve(ip: String, settings: AdminSecurityProperties.LoginThrottle): Ticket? {
        val now = clock.millis()
        val existing = lanes[ip]
        if ((existing?.waiting ?: 0) >= settings.maxWaitingPerIp || waitingTotal >= settings.maxWaitingTotal) {
            return null
        }
        prune(now)
        val lane = existing ?: Lane().also { lanes[ip] = it }
        val slot = slotFor(lane, now, settings)
        val wait = Duration.ofMillis(slot - now)
        if (wait > MAX_WAIT) {
            return null
        }
        admit(lane, slot, settings)
        return Ticket(ip, wait)
    }

    private fun slotFor(lane: Lane, now: Long, settings: AdminSecurityProperties.LoginThrottle): Long {
        if (lane.waiting == 0) {
            // 기다리는 요청이 없으면 다음 차례는 간격 하나 안이다. 시계가 뒤로 가도 그보다 멀게 남지 않는다.
            lane.nextSlot = minOf(lane.nextSlot, now + settings.interval.toMillis())
        }
        return maxOf(now, lane.nextSlot)
    }

    private fun admit(lane: Lane, slot: Long, settings: AdminSecurityProperties.LoginThrottle) {
        lane.nextSlot = slot + settings.interval.toMillis()
        lane.waiting++
        waitingTotal++
    }

    @Synchronized
    fun release(ticket: Ticket) {
        val lane = lanes[ticket.ip] ?: return
        lane.waiting--
        waitingTotal--
    }

    @Synchronized
    fun waitingTotal(): Int = waitingTotal

    private fun prune(now: Long) {
        if (lanes.size < PRUNE_THRESHOLD || now in lastPrune..<lastPrune + PRUNE_EVERY_MILLIS) {
            return
        }
        lastPrune = now
        lanes.entries.removeIf { it.value.waiting == 0 && it.value.nextSlot <= now }
    }

    data class Ticket(val ip: String, val wait: Duration)

    private class Lane {
        var nextSlot: Long = 0
        var waiting: Int = 0
    }

    companion object {
        val MAX_WAIT: Duration = Duration.ofSeconds(45)
        private const val PRUNE_THRESHOLD = 1_000
        private const val PRUNE_EVERY_MILLIS = 1_000L
    }
}
