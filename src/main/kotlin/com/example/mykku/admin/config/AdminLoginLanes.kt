package com.example.mykku.admin.config

import java.time.Clock
import java.time.Duration

class AdminLoginLanes(private val clock: Clock) {

    private val lanes = HashMap<String, Lane>()
    private var waitingTotal = 0

    @Synchronized
    fun reserve(ip: String, settings: AdminSecurityProperties.LoginThrottle): Ticket? {
        val now = clock.millis()
        prune(now)
        val lane = lanes.getOrPut(ip) { Lane() }
        if (lane.waiting >= settings.maxWaitingPerIp || waitingTotal >= settings.maxWaitingTotal) {
            return null
        }
        val slot = maxOf(now, lane.nextSlot)
        val wait = Duration.ofMillis(slot - now)
        if (wait > MAX_WAIT) {
            return null
        }
        lane.nextSlot = slot + settings.interval.toMillis()
        lane.waiting++
        waitingTotal++
        return Ticket(ip, wait)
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
        if (lanes.size < PRUNE_THRESHOLD) {
            return
        }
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
    }
}
