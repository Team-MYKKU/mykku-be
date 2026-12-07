package com.example.mykku.util

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@DisplayName("실행기 비우기 - 앞서 맡긴 작업이 모두 끝나야 돌아오고, 제한 시간 안에 끝나지 않으면 실패한다 (테스트 도구)")
class ExecutorDrainTest {

    @ParameterizedTest(name = "스레드 {0}개")
    @ValueSource(ints = [1, 2, 3])
    fun `앞서 맡긴 작업이 모두 끝난 뒤에야 돌아온다`(threads: Int) {
        val executor = executor(threads)
        val finished = AtomicInteger()
        val task = Runnable { slowlyCount(finished) }
        try {
            repeat(TASKS) { executor.execute(task) }
            ExecutorDrain.await(executor, Duration.ofSeconds(10))
            assertThat(finished).hasValue(TASKS)
        } finally {
            executor.shutdown()
        }
    }

    @Test
    fun `앞서 맡긴 작업이 제한 시간 안에 끝나지 않으면 실행기 이름과 함께 실패한다`() {
        val executor = executor(2)
        val release = CountDownLatch(1)
        try {
            executor.execute { release.await(10, TimeUnit.SECONDS) }
            assertThatThrownBy { ExecutorDrain.await(executor, Duration.ofMillis(200)) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessageContaining("drain-probe-")
        } finally {
            ExecutorDrain.releaseAndShutdown(executor, release, Duration.ofSeconds(10))
        }
    }

    @Test
    fun `막아 둔 작업을 풀고 닫으면 실행 중인 작업과 대기 작업을 인터럽트하지 않고 끝낸 뒤 실행기가 종료된 다음에 돌아온다`() {
        val executor = executor(1)
        val release = CountDownLatch(1)
        val interrupted = AtomicBoolean(false)
        val finished = AtomicInteger()
        executor.execute {
            awaitRecordingInterrupt(release, interrupted)
            finished.incrementAndGet()
        }
        executor.execute { finished.incrementAndGet() }

        ExecutorDrain.releaseAndShutdown(executor, release, Duration.ofSeconds(10))

        assertThat(interrupted).isFalse()
        assertThat(finished).hasValue(2)
        assertThat(executor.threadPoolExecutor.isTerminated).isTrue()
    }

    private fun awaitRecordingInterrupt(release: CountDownLatch, interrupted: AtomicBoolean) {
        try {
            release.await(10, TimeUnit.SECONDS)
        } catch (exception: InterruptedException) {
            interrupted.set(true)
        }
    }

    private fun slowlyCount(finished: AtomicInteger) {
        Thread.sleep(WORK_MILLIS)
        finished.incrementAndGet()
    }

    private fun executor(threads: Int): ThreadPoolTaskExecutor = ThreadPoolTaskExecutor().apply {
        corePoolSize = threads
        maxPoolSize = threads
        setThreadNamePrefix("drain-probe-")
        initialize()
    }

    private companion object {
        const val TASKS = 6
        const val WORK_MILLIS = 50L
    }
}
