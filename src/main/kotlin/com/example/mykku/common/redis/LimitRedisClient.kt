package com.example.mykku.common.redis

import org.redisson.api.RedissonClient
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.concurrent.CompletionStage
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

class LimitRedisClient(private val redisson: RedissonClient) {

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
        redisson.shutdown()
    }

    private fun <T> call(
        remaining: Duration,
        operation: String,
        target: String,
        command: (RedissonClient) -> CompletionStage<T>
    ): T? = try {
        command(redisson).toCompletableFuture().get(remaining.toNanos(), TimeUnit.NANOSECONDS)
    } catch (exception: InterruptedException) {
        Thread.currentThread().interrupt()
        failed(operation, target, exception)
    } catch (exception: Exception) {
        failed(operation, target, exception)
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
    }
}
