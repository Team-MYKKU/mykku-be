package com.example.mykku.auth.adapter.output.oauth.client

import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException

class SingleFlight {

    private val lock = Any()
    private var inFlight: CompletableFuture<Unit>? = null

    fun join(fetch: () -> Unit): Flight = checkNotNull(joinOrStartIf({ true }, fetch))

    fun joinOrStartIf(mayStart: () -> Boolean, fetch: () -> Unit): Flight? {
        val (future, leader) = synchronized(lock) { joinOrStart(mayStart) } ?: return null
        if (leader) {
            run(future, fetch)
        }
        return Flight(future, leader)
    }

    private fun joinOrStart(mayStart: () -> Boolean): Pair<CompletableFuture<Unit>, Boolean>? {
        inFlight?.let { return it to false }
        if (!mayStart()) {
            return null
        }
        val started = CompletableFuture<Unit>()
        inFlight = started
        return started to true
    }

    private fun run(future: CompletableFuture<Unit>, fetch: () -> Unit) {
        val outcome = runCatching(fetch)
        synchronized(lock) { inFlight = null }
        outcome.fold({ future.complete(Unit) }, { future.completeExceptionally(it) })
    }

    class Flight(private val future: CompletableFuture<Unit>, val leader: Boolean) {

        fun failure(): Throwable? = try {
            future.join()
            null
        } catch (exception: CompletionException) {
            exception.cause ?: exception
        }
    }
}
