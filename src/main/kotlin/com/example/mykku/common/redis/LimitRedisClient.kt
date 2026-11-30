package com.example.mykku.common.redis

import org.redisson.api.RedissonClient
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class LimitRedisClient(
    private val redisson: RedissonClient,
    private val submitter: ExecutorService = newSubmitter()
) {

    private val log = LoggerFactory.getLogger(LimitRedisClient::class.java)

    fun <T> await(
        budget: RedisCallBudget,
        operation: String,
        target: String,
        command: (RedissonClient) -> CompletionStage<T>
    ): T? {
        val remaining = budget.remaining()
        if (remaining.isZero) {
            log.warn(BUDGET_EXHAUSTED, operation, target)
            return null
        }
        val started = System.nanoTime()
        try {
            return call(remaining, operation, target, command)
        } finally {
            budget.spend(Duration.ofNanos(System.nanoTime() - started))
        }
    }

    fun shutdown() {
        submitter.shutdownNow()
        redisson.shutdown()
    }

    private fun <T> call(
        remaining: Duration,
        operation: String,
        target: String,
        command: (RedissonClient) -> CompletionStage<T>
    ): T? {
        val result = CompletableFuture<T>()
        val client = redisson
        val caller = Thread.currentThread().name
        return try {
            submitter.execute { onBehalfOf(caller) { submit(result, client, command) } }
            result.get(remaining.toNanos(), TimeUnit.NANOSECONDS)
        } catch (exception: InterruptedException) {
            Thread.currentThread().interrupt()
            failed(operation, target, exception)
        } catch (exception: Exception) {
            failed(operation, target, exception)
        } finally {
            result.cancel(false)
        }
    }

    private fun <T> submit(
        result: CompletableFuture<T>,
        client: RedissonClient,
        command: (RedissonClient) -> CompletionStage<T>
    ) {
        if (result.isDone) {
            return
        }
        try {
            command(client).whenComplete { value, error -> settle(result, value, error) }
        } catch (exception: Exception) {
            result.completeExceptionally(exception)
        }
    }

    private fun onBehalfOf(caller: String, task: () -> Unit) {
        val worker = Thread.currentThread()
        val ownName = worker.name
        worker.name = "$caller$CALLER_SEPARATOR$ownName"
        try {
            task()
        } finally {
            worker.name = ownName
        }
    }

    private fun <T> settle(result: CompletableFuture<T>, value: T, error: Throwable?) {
        if (error != null) result.completeExceptionally(error) else result.complete(value)
    }

    private fun <T> failed(operation: String, target: String, exception: Exception): T? {
        val cause = (exception as? ExecutionException)?.cause ?: exception
        log.warn(CALL_FAILED, operation, target, cause.javaClass.simpleName)
        return null
    }

    private companion object {
        const val BUDGET_EXHAUSTED =
            "요청당 한도용 Redis 대기 합계 예산을 다 써서 이 연산을 건너뛰고 요청을 계속합니다: operation={}, target={}"
        const val CALL_FAILED =
            "한도용 Redis 호출이 실패해 이 연산의 결과 없이 요청을 계속합니다: operation={}, target={}, cause={}"
        const val CALLER_SEPARATOR = " -> "
        const val SUBMIT_THREADS = 4
        const val SUBMIT_QUEUE = 64
        const val SUBMIT_IDLE_SECONDS = 60L

        fun newSubmitter(): ExecutorService = ThreadPoolExecutor(
            SUBMIT_THREADS,
            SUBMIT_THREADS,
            SUBMIT_IDLE_SECONDS,
            TimeUnit.SECONDS,
            ArrayBlockingQueue(SUBMIT_QUEUE),
            submitterThreads()
        ).apply { allowCoreThreadTimeOut(true) }

        private fun submitterThreads(): ThreadFactory {
            val created = AtomicInteger()
            return ThreadFactory { task ->
                Thread(task, "limit-redis-submit-${created.incrementAndGet()}").apply { isDaemon = true }
            }
        }
    }
}
