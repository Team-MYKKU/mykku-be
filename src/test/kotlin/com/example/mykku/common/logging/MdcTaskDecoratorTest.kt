package com.example.mykku.common.logging

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.MDC
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@DisplayName("MDC TaskDecorator - 제출 시점 MDC를 실행 스레드에 심고 끝나면 실행 전 값으로 되돌린다 (OPS-11)")
class MdcTaskDecoratorTest {

    private val worker: ExecutorService = Executors.newSingleThreadExecutor()

    @AfterEach
    fun tearDown() {
        MDC.clear()
        worker.shutdownNow()
    }

    @Test
    fun `장식한 작업은 원래 작업을 delegate로 꺼낼 수 있는 래퍼다`() {
        val task = Runnable {}

        val decorated = MdcTaskDecorator.decorate(task)

        assertThat(decorated).isInstanceOfSatisfying(MdcPropagatingRunnable::class.java) {
            assertThat(it.delegate).isSameAs(task)
        }
    }

    @Test
    fun `다른 스레드에서 실행해도 제출 시점 MDC 사본을 보고 제출 뒤 바꾼 값은 보지 않는다`() {
        MDC.setContextMap(SUBMITTED)
        val seen = AtomicReference<Map<String, String>>()
        val decorated = MdcTaskDecorator.decorate { seen.set(currentMdc()) }
        MDC.put(KEY, "changed-after-submit")

        runOnWorker(decorated)

        assertThat(seen.get()).isEqualTo(SUBMITTED)
    }

    @Test
    fun `실행 스레드에 있던 MDC는 작업이 MDC를 바꿔도 끝나면 그대로 되돌린다`() {
        val decorated = decoratedWith(SUBMITTED) { MDC.put("task-only", "x") }
        MDC.setContextMap(WORKER_OWN)

        decorated.run()

        assertThat(currentMdc()).isEqualTo(WORKER_OWN)
    }

    @Test
    fun `실행 스레드에 MDC가 없었으면 작업이 끝난 뒤 비우고 같은 스레드의 다음 작업으로 새지 않는다`() {
        runOnWorker(decoratedWith(SUBMITTED) {})
        val seenByNext = AtomicReference<Map<String, String>>()

        runOnWorker { seenByNext.set(currentMdc()) }

        assertThat(seenByNext.get()).isEmpty()
    }

    @Test
    fun `제출 시점 MDC가 없으면 실행 중에는 비우고 끝나면 실행 스레드 MDC를 되돌린다`() {
        val seen = AtomicReference<Map<String, String>>()
        val decorated = decoratedWith(emptyMap()) { seen.set(currentMdc()) }
        MDC.setContextMap(WORKER_OWN)

        decorated.run()

        assertThat(seen.get()).isEmpty()
        assertThat(currentMdc()).isEqualTo(WORKER_OWN)
    }

    @Test
    fun `작업이 예외를 던져도 MDC를 되돌리고 같은 예외를 던진다`() {
        val failure = IllegalStateException("boom")
        val decorated = decoratedWith(SUBMITTED) { throw failure }
        MDC.setContextMap(WORKER_OWN)

        assertThatThrownBy { decorated.run() }.isSameAs(failure)
        assertThat(currentMdc()).isEqualTo(WORKER_OWN)
    }

    @Test
    fun `MDC 사본이 null인 래퍼도 예외 없이 작업을 실행하고 MDC를 비워 둔다`() {
        val ran = AtomicBoolean()

        MdcPropagatingRunnable({ ran.set(true) }, null).run()

        assertThat(ran).isTrue()
        assertThat(currentMdc()).isEmpty()
    }

    private fun decoratedWith(context: Map<String, String>, action: () -> Unit): Runnable {
        MDC.setContextMap(context)
        val decorated = MdcTaskDecorator.decorate(Runnable { action() })
        MDC.clear()
        return decorated
    }

    private fun runOnWorker(task: Runnable) {
        worker.submit(task).get(5, TimeUnit.SECONDS)
    }

    private fun currentMdc(): Map<String, String> = MDC.getCopyOfContextMap().orEmpty()

    private companion object {
        const val KEY = "trace-key"
        val SUBMITTED = mapOf(KEY to "submitted", "other" to "kept")
        val WORKER_OWN = mapOf("worker-own" to "value")
    }
}
