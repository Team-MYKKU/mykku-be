package com.example.mykku.config

import com.example.mykku.common.logging.MdcTaskDecorator
import com.example.mykku.common.logging.RequestLogContext.REQUEST_ID_KEY
import com.example.mykku.common.logging.RequestLogContext.TRACE_ID_KEY
import com.example.mykku.config.ImageCleanupAsyncConfig.Companion.EXECUTOR_BEAN_NAME
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.slf4j.MDC
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.core.task.TaskDecorator
import org.springframework.core.task.TaskExecutor
import org.springframework.scheduling.annotation.Async
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.function.Supplier

@DisplayName("비동기 실행기 MDC 전파 - 운영 배선 그대로 띄운 실행기 세 개와 @Async 경로 (OPS-11)")
class AsyncMdcPropagationTest {

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(
            AsyncConfig::class.java,
            TitleAwardAsyncConfig::class.java,
            ImageCleanupAsyncConfig::class.java
        )
        .withConfiguration(AutoConfigurations.of(TaskExecutionAutoConfiguration::class.java))
        .withBean("entityManagerFactory", Any::class.java, Supplier { Any() })
        .withBean("dataSource", Any::class.java, Supplier { Any() })
        .withBean(AsyncMdcProbe::class.java)

    @AfterEach
    fun clearMdc() {
        MDC.clear()
    }

    @Test
    fun `TaskDecorator 빈은 MdcTaskDecorator 하나라 Boot가 applicationTaskExecutor에 붙인다`() {
        contextRunner.run { context ->
            assertThat(context.getBeansOfType(TaskDecorator::class.java).values).containsExactly(MdcTaskDecorator)
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["applicationTaskExecutor", "titleAwardExecutor", EXECUTOR_BEAN_NAME])
    fun `실행기에 맡긴 작업은 실행기 스레드에서 제출 시점 MDC를 본다`(executorName: String) {
        contextRunner.run { context ->
            MDC.setContextMap(REQUEST_MDC)

            val seen = runAndCapture(context.getBean(executorName, TaskExecutor::class.java))

            assertThat(seen.thread).isNotEqualTo(Thread.currentThread().name)
            assertThat(seen.mdc).isEqualTo(REQUEST_MDC)
        }
    }

    @Test
    fun `@Async 메서드는 지정한 실행기 스레드에서 호출자의 MDC를 본다`() {
        contextRunner.run { context ->
            val probe = context.getBean(AsyncMdcProbe::class.java)
            MDC.setContextMap(REQUEST_MDC)

            val onApplication = CompletableFuture<Captured>().also { probe.onApplicationTaskExecutor(it) }
            val onTitleAward = CompletableFuture<Captured>().also { probe.onTitleAwardExecutor(it) }

            assertCaptured(onApplication, "task-")
            assertCaptured(onTitleAward, "title-award-")
        }
    }

    @Test
    fun `MDC 없이 맡긴 다음 작업은 시작할 때 MDC를 비워 같은 실행기 스레드에서도 앞 작업의 MDC를 보지 않는다`() {
        contextRunner.run { context ->
            val executor = context.getBean("titleAwardExecutor", TaskExecutor::class.java)
            MDC.setContextMap(REQUEST_MDC)
            val first = runAndCapture(executor)
            MDC.clear()

            val second = runAndCapture(executor)

            assertThat(second.thread).isEqualTo(first.thread)
            assertThat(second.mdc).isEmpty()
        }
    }

    @Test
    fun `작업이 끝나면 실행기 스레드 MDC를 작업 전으로 되돌려 장식 없이 같은 스레드에서 도는 다음 작업도 앞 작업의 MDC를 보지 않는다`() {
        contextRunner.run { context ->
            val executor = context.getBean("titleAwardExecutor", ThreadPoolTaskExecutor::class.java)
            MDC.setContextMap(REQUEST_MDC)
            val first = runAndCapture(executor)
            MDC.clear()
            executor.setTaskDecorator(PASS_THROUGH)

            val undecorated = runAndCapture(executor)

            assertThat(first.mdc).isEqualTo(REQUEST_MDC)
            assertThat(undecorated.thread).isEqualTo(first.thread)
            assertThat(undecorated.mdc).isEmpty()
        }
    }

    @Test
    fun `이미지 정리 실행기가 포화되어 제출 스레드에서 실행해도 작업 뒤 제출 스레드 MDC는 그대로다`() {
        contextRunner.run { context ->
            val executor = context.getBean(EXECUTOR_BEAN_NAME, ThreadPoolTaskExecutor::class.java)
            val release = CountDownLatch(1)
            try {
                saturate(executor, release)
                assertRunsOnSubmittingThreadKeepingMdc(executor)
            } finally {
                release.countDown()
            }
        }
    }

    private fun assertRunsOnSubmittingThreadKeepingMdc(executor: ThreadPoolTaskExecutor) {
        MDC.setContextMap(REQUEST_MDC)

        val seen = runAndCapture(executor) { MDC.put("task-only", "x") }

        assertThat(seen.thread).isEqualTo(Thread.currentThread().name)
        assertThat(seen.mdc).isEqualTo(REQUEST_MDC)
        assertThat(MDC.getCopyOfContextMap()).isEqualTo(REQUEST_MDC)
    }

    private fun saturate(executor: ThreadPoolTaskExecutor, release: CountDownLatch) {
        repeat(executor.maxPoolSize + executor.queueCapacity) {
            executor.execute { release.await(10, TimeUnit.SECONDS) }
        }
    }

    private fun runAndCapture(executor: TaskExecutor, afterCapture: () -> Unit = {}): Captured {
        val result = CompletableFuture<Captured>()
        executor.execute {
            result.complete(Captured.current())
            afterCapture()
        }
        return result.get(5, TimeUnit.SECONDS)
    }

    private fun assertCaptured(future: CompletableFuture<Captured>, threadPrefix: String) {
        val seen = future.get(5, TimeUnit.SECONDS)
        assertThat(seen.thread).startsWith(threadPrefix)
        assertThat(seen.mdc).isEqualTo(REQUEST_MDC)
    }

    data class Captured(val thread: String, val mdc: Map<String, String>) {
        companion object {
            fun current(): Captured = Captured(Thread.currentThread().name, MDC.getCopyOfContextMap().orEmpty())
        }
    }

    open class AsyncMdcProbe {

        @Async("applicationTaskExecutor")
        open fun onApplicationTaskExecutor(result: CompletableFuture<Captured>) {
            result.complete(Captured.current())
        }

        @Async("titleAwardExecutor")
        open fun onTitleAwardExecutor(result: CompletableFuture<Captured>) {
            result.complete(Captured.current())
        }
    }

    private companion object {
        val REQUEST_MDC = mapOf(REQUEST_ID_KEY to "abc-123", TRACE_ID_KEY to "3f2504e0-4f89-41d3-9a0c-0305e82c3301")
        val PASS_THROUGH = TaskDecorator { it }
    }
}
