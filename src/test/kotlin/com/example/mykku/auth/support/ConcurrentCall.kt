package com.example.mykku.auth.support

import org.awaitility.Awaitility.await
import java.time.Duration
import java.util.concurrent.locks.LockSupport

class ConcurrentCall<T>(name: String, block: () -> T) {

    @Volatile
    private var outcome: Result<T>? = null

    private val thread = Thread({ outcome = runCatching(block) }, name).apply {
        isDaemon = true
        start()
    }

    fun awaitFinishedOrWaiting() {
        await().atMost(TIMEOUT).until { !thread.isAlive || thread.state in WAITING_STATES }
    }

    fun awaitWaitingForSharedFetch() {
        await().atMost(TIMEOUT).until { thread.state == Thread.State.WAITING && parkedOnFuture() }
    }

    fun outcome(): Result<T> {
        thread.join(TIMEOUT.toMillis())
        return checkNotNull(outcome) { "${thread.name} 스레드가 ${TIMEOUT.seconds}초 안에 끝나지 않았습니다" }
    }

    private fun parkedOnFuture(): Boolean = LockSupport.getBlocker(thread)?.javaClass?.name == FUTURE_SIGNALLER

    private companion object {
        val TIMEOUT: Duration = Duration.ofSeconds(20)
        val WAITING_STATES = setOf(Thread.State.WAITING, Thread.State.TIMED_WAITING, Thread.State.BLOCKED)
        const val FUTURE_SIGNALLER = "java.util.concurrent.CompletableFuture\$Signaller"
    }
}
