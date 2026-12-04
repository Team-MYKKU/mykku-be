package com.example.mykku.config

import ch.qos.logback.classic.Level
import com.example.mykku.common.logging.MdcTaskDecorator
import com.example.mykku.common.logging.RequestLogContext.REQUEST_ID_KEY
import com.example.mykku.config.ImageCompensationAsyncConfig.Companion.EXECUTOR_BEAN_NAME
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.slf4j.MDC
import org.springframework.beans.factory.annotation.BeanFactoryAnnotationUtils
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.core.task.SyncTaskExecutor
import org.springframework.core.task.TaskDecorator
import org.springframework.core.task.TaskExecutor
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@DisplayName("이미지 보상 삭제 실행기 - 스레드 1·큐 100·MDC 전파·포화와 종료 때 예외 없이 버림·종료 때 남은 작업 마침 (BUG-22)")
class ImageCompensationAsyncConfigTest {

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(AsyncConfig::class.java, ImageCompensationAsyncConfig::class.java)
        .withConfiguration(AutoConfigurations.of(TaskExecutionAutoConfiguration::class.java))

    @AfterEach
    fun clearMdc() {
        MDC.clear()
    }

    @Test
    fun `보상 삭제 실행기는 스레드 1개와 큐 100이고 image-compensation- 스레드 이름을 쓴다`() {
        contextRunner.run { context ->
            val executor = context.getBean(EXECUTOR_BEAN_NAME, ThreadPoolTaskExecutor::class.java)

            assertThat(listOf(executor.corePoolSize, executor.maxPoolSize, executor.queueCapacity))
                .containsExactly(1, 1, 100)
            assertThat(executor.threadNamePrefix).isEqualTo("image-compensation-")
        }
    }

    @Test
    fun `보상 삭제 실행기는 형식만으로 주입되지 않아 Boot applicationTaskExecutor와 TaskDecorator 하나가 그대로다`() {
        contextRunner.run { context ->
            val qualified = BeanFactoryAnnotationUtils.qualifiedBeanOfType(
                context.beanFactory, TaskExecutor::class.java, EXECUTOR_BEAN_NAME
            )

            assertThat(context.getBean(TaskExecutor::class.java)).isSameAs(context.getBean("applicationTaskExecutor"))
            assertThat(qualified).isSameAs(context.getBean(EXECUTOR_BEAN_NAME))
            assertThat(context.getBeansOfType(TaskDecorator::class.java).values).containsExactly(MdcTaskDecorator)
        }
    }

    @Test
    fun `같은 이름의 실행기 빈이 먼저 있으면 운영 실행기를 만들지 않고 그 빈을 쓴다`() {
        val existing = SyncTaskExecutor()

        contextRunner.withBean(EXECUTOR_BEAN_NAME, TaskExecutor::class.java, { existing }).run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context.getBean(EXECUTOR_BEAN_NAME)).isSameAs(existing)
            assertThat(context.getBeansOfType(ThreadPoolTaskExecutor::class.java)).doesNotContainKey(EXECUTOR_BEAN_NAME)
        }
    }

    @Test
    fun `보상 삭제 실행기에 맡긴 작업은 실행기 스레드에서 제출 시점 MDC를 본다`() {
        contextRunner.run { context ->
            val executor = context.getBean(EXECUTOR_BEAN_NAME, TaskExecutor::class.java)
            MDC.put(REQUEST_ID_KEY, "abc-123")
            val seen = CompletableFuture<Pair<String, String?>>()
            executor.execute { seen.complete(Thread.currentThread().name to MDC.get(REQUEST_ID_KEY)) }

            assertThat(seen.get(5, TimeUnit.SECONDS)).isEqualTo("image-compensation-1" to "abc-123")
        }
    }

    @Test
    fun `스레드와 큐가 모두 차면 예외 없이 작업을 버리고 맡긴 스레드에서 돌리지 않으며 WARN 한 줄만 남긴다`() {
        val release = CountDownLatch(1)
        val executor = initializedExecutor()
        try {
            saturate(executor, release)
            val ranHere = AtomicBoolean(false)
            val warnings = warningsWhileSubmitting(executor) { ranHere.set(true) }
            assertThat(warnings).singleElement().asString().contains("가득 차", "버립니다", "queueCapacity=100")
            assertThat(ranHere).isFalse()
        } finally {
            release.countDown()
            executor.shutdown()
        }
    }

    @Test
    fun `컨텍스트가 닫혀 실행기가 종료된 뒤 맡긴 작업은 예외 없이 버리고 큐 포화 WARN이 아닌 종료 INFO로 남긴다`() {
        contextRunner.run { context ->
            val executor = context.getBean(EXECUTOR_BEAN_NAME, ThreadPoolTaskExecutor::class.java)
            context.close()
            assertDropsAfterShutdown(executor)
        }
    }

    @Test
    fun `종료할 때 이미 맡긴 보상 삭제는 버리지 않고 끝날 때까지 기다린다`() {
        val finished = AtomicBoolean(false)
        val executor = initializedExecutor()
        executor.execute { Thread.sleep(SLOW_TASK_MILLIS).also { finished.set(true) } }

        executor.shutdown()

        assertThat(finished).isTrue()
        assertThat(executor.threadPoolExecutor.isTerminated).isTrue()
    }

    private fun assertDropsAfterShutdown(executor: ThreadPoolTaskExecutor) {
        val ran = CountDownLatch(1)
        LogCapture(ImageCompensationAsyncConfig::class.java).use { logs ->
            assertDoesNotThrow { executor.execute { ran.countDown() } }
            assertThat(logs.messages(Level.WARN)).isEmpty()
            assertThat(logs.messages(Level.INFO)).singleElement().asString().contains("종료 중", "버립니다")
        }
        assertThat(executor.threadPoolExecutor.isShutdown).isTrue()
        assertThat(ran.await(200, TimeUnit.MILLISECONDS)).isFalse()
    }

    private fun warningsWhileSubmitting(executor: TaskExecutor, task: Runnable): List<String> =
        LogCapture(ImageCompensationAsyncConfig::class.java).use { logs ->
            assertDoesNotThrow { executor.execute(task) }
            assertThat(logs.messages(Level.INFO)).isEmpty()
            logs.messages(Level.WARN)
        }

    private fun saturate(executor: ThreadPoolTaskExecutor, release: CountDownLatch) {
        repeat(executor.maxPoolSize + executor.queueCapacity) {
            executor.execute { release.await(5, TimeUnit.SECONDS) }
        }
    }

    private fun initializedExecutor(): ThreadPoolTaskExecutor =
        ImageCompensationAsyncConfig().imageCompensationExecutor().apply { initialize() }

    private companion object {
        const val SLOW_TASK_MILLIS = 300L
    }
}
