package com.example.mykku.config

import ch.qos.logback.classic.Level
import com.example.mykku.common.logging.MdcTaskDecorator
import com.example.mykku.common.logging.RequestLogContext.REQUEST_ID_KEY
import com.example.mykku.config.NotificationAsyncConfig.Companion.EXECUTOR_BEAN_NAME
import com.example.mykku.util.ExecutorDrain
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
import org.springframework.boot.test.context.assertj.AssertableApplicationContext
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.core.task.SyncTaskExecutor
import org.springframework.core.task.TaskExecutor
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.util.ReflectionTestUtils
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.function.Supplier

@DisplayName("알림 실행기 - 운영 배선: 스레드 2·큐 500·MDC 전파·포화·종료 시 버림, Boot 기본 실행기와 함께 (ARCH-14)")
class NotificationAsyncConfigTest {

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(AsyncConfig::class.java, NotificationAsyncConfig::class.java)
        .withConfiguration(AutoConfigurations.of(TaskExecutionAutoConfiguration::class.java))

    @AfterEach
    fun clearMdc() {
        MDC.clear()
    }

    @Test
    fun `알림 실행기는 코어·최대 스레드 2와 큐 500이고 notification- 스레드 이름과 MdcTaskDecorator를 쓴다`() {
        contextRunner.run { context ->
            val executor = notificationExecutor(context)

            assertThat(listOf(executor.corePoolSize, executor.maxPoolSize, executor.queueCapacity))
                .containsExactly(2, 2, 500)
            assertThat(executor.threadNamePrefix).isEqualTo("notification-")
            assertThat(ReflectionTestUtils.getField(executor, "taskDecorator")).isSameAs(MdcTaskDecorator)
        }
    }

    @Test
    fun `알림 실행기는 형식만으로 주입되지 않아 Boot applicationTaskExecutor가 그대로고 한정자로는 찾는다`() {
        contextRunner.run { context ->
            val qualified = BeanFactoryAnnotationUtils
                .qualifiedBeanOfType(context.beanFactory, Executor::class.java, EXECUTOR_BEAN_NAME)

            assertThat(context.getBean(TaskExecutor::class.java)).isSameAs(context.getBean("applicationTaskExecutor"))
            assertThat(qualified).isSameAs(notificationExecutor(context))
        }
    }

    @Test
    fun `같은 이름의 실행기 빈이 먼저 있으면 운영 실행기를 만들지 않아 테스트 대역이 이긴다`() {
        val replacement = SyncTaskExecutor()

        contextRunner.withBean(EXECUTOR_BEAN_NAME, TaskExecutor::class.java, Supplier { replacement }).run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context.getBean(EXECUTOR_BEAN_NAME)).isSameAs(replacement)
        }
    }

    @Test
    fun `알림 실행기에 맡긴 작업은 notification- 실행기 스레드에서 제출 시점 MDC를 본다`() {
        contextRunner.run { context ->
            MDC.put(REQUEST_ID_KEY, "req-notify-1")

            val seen = CompletableFuture<Pair<String, String?>>()
            val executor = notificationExecutor(context)
            executor.execute { seen.complete(Thread.currentThread().name to MDC.get(REQUEST_ID_KEY)) }

            assertThat(seen.get(5, TimeUnit.SECONDS)).isEqualTo("notification-1" to "req-notify-1")
        }
    }

    @Test
    fun `스레드와 큐가 모두 차면 예외 없이 작업을 버리고 큐 크기를 담은 WARN 한 줄만 남긴다`() {
        val release = CountDownLatch(1)
        val executor = NotificationAsyncConfig().notificationExecutor().apply { initialize() }
        try {
            repeat(executor.maxPoolSize) { executor.execute { release.await(5, TimeUnit.SECONDS) } }
            repeat(executor.queueCapacity) { executor.execute(NOTHING) }
            assertThat(logsWhileSubmitting(executor)).isEqualTo(logs(warn = listOf(DROPPED_WHEN_FULL)))
        } finally {
            ExecutorDrain.releaseAndShutdown(executor, release, Duration.ofSeconds(5))
        }
    }

    @Test
    fun `컨텍스트가 닫혀 실행기가 종료된 뒤 맡긴 작업은 예외 없이 버리고 큐 포화 WARN이 아닌 종료 INFO로 남긴다`() {
        contextRunner.run { context ->
            val executor = notificationExecutor(context)
            context.close()

            assertThat(logsWhileSubmitting(executor)).isEqualTo(logs(info = listOf(DROPPED_ON_SHUTDOWN)))
            assertThat(executor.threadPoolExecutor.isShutdown).isTrue()
        }
    }

    private fun logsWhileSubmitting(executor: TaskExecutor): Map<Level, List<String>> {
        val ran = CountDownLatch(1)
        val messages = LogCapture(NotificationAsyncConfig::class.java).use { capture ->
            assertDoesNotThrow { executor.execute { ran.countDown() } }
            LEVELS.associateWith { capture.messages(it) }
        }
        assertThat(ran.await(200, TimeUnit.MILLISECONDS)).isFalse()
        return messages
    }

    private fun logs(warn: List<String> = emptyList(), info: List<String> = emptyList()): Map<Level, List<String>> =
        mapOf(Level.ERROR to emptyList(), Level.WARN to warn, Level.INFO to info)

    private fun notificationExecutor(context: AssertableApplicationContext): ThreadPoolTaskExecutor =
        context.getBean(EXECUTOR_BEAN_NAME, ThreadPoolTaskExecutor::class.java)

    private companion object {
        val NOTHING = Runnable { }
        val LEVELS = listOf(Level.ERROR, Level.WARN, Level.INFO)
        const val DROPPED_WHEN_FULL = "알림 실행기 큐가 가득 차 알림 작업을 버립니다: queueCapacity=500"
        const val DROPPED_ON_SHUTDOWN = "알림 실행기가 종료 중이라 알림 작업을 버립니다"
    }
}
