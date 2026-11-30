package com.example.mykku.auth.adapter.output.oauth.client

import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

class RetiredAppleKeys {

    private val missingSince = ConcurrentHashMap<String, Instant>()

    fun record(published: Set<String>, cached: Set<String>, at: Instant) {
        missingSince.keys.retainAll(cached)
        published.forEach { missingSince.remove(it) }
        cached.filterNot { it in published }.forEach { missingSince.putIfAbsent(it, at) }
    }

    fun missingSince(kid: String): Instant? = missingSince[kid]

    fun size(): Int = missingSince.size
}
