package com.example.mykku.util

import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

object ExecutorDrain {

    fun await(executor: ThreadPoolTaskExecutor, timeout: Duration) {
        val joined = holdEveryThread(executor, timeout).map { barrier ->
            runCatching { barrier.get(timeout.toMillis(), TimeUnit.MILLISECONDS) }.getOrDefault(false)
        }
        check(joined.all { it }) {
            "실행기(${executor.threadNamePrefix})에 앞서 맡긴 작업이 ${timeout.toMillis()}ms 안에 끝나지 않았습니다"
        }
    }

    fun releaseAndShutdown(executor: ThreadPoolTaskExecutor, release: CountDownLatch, timeout: Duration) {
        release.countDown()
        executor.initiateShutdown()
        check(executor.threadPoolExecutor.awaitTermination(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
            "실행기(${executor.threadNamePrefix})가 풀어 준 작업을 ${timeout.toMillis()}ms 안에 끝내고 닫히지 않았습니다"
        }
    }

    private fun holdEveryThread(executor: ThreadPoolTaskExecutor, timeout: Duration): List<Future<Boolean>> {
        val everyThreadHeld = CountDownLatch(executor.maxPoolSize)
        return List(executor.maxPoolSize) {
            executor.submit(Callable {
                everyThreadHeld.countDown()
                everyThreadHeld.await(timeout.toMillis(), TimeUnit.MILLISECONDS)
            })
        }
    }
}
