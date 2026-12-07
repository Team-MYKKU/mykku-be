package com.example.mykku.config

import ch.qos.logback.classic.Level
import com.example.mykku.common.logging.MdcTaskDecorator
import com.example.mykku.common.logging.RequestLogContext.REQUEST_ID_KEY
import com.example.mykku.config.AuthObservationAsyncConfig.Companion.EXECUTOR_BEAN_NAME
import com.example.mykku.util.ExecutorDrain
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.slf4j.MDC
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.core.task.TaskDecorator
import org.springframework.core.task.TaskExecutor
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@DisplayName("인증 관측 실행기 - 운영 배선: 스레드 1(맡긴 순서대로)·큐 200·MDC 전파·포화·종료 시 버림, Boot 기본 실행기와 함께 (SEC-06·SEC-09)")
class AuthObservationAsyncConfigTest {

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(AsyncConfig::class.java, AuthObservationAsyncConfig::class.java)
        .withConfiguration(AutoConfigurations.of(TaskExecutionAutoConfiguration::class.java))

    @AfterEach
    fun clearMdc() {
        MDC.clear()
    }

    @Test
    fun `관측 실행기는 맡긴 순서대로 처리하도록 스레드 1개와 큐 200이고 auth-observe- 스레드 이름을 쓴다`() {
        contextRunner.run { context ->
            val executor = context.getBean(EXECUTOR_BEAN_NAME, ThreadPoolTaskExecutor::class.java)

            assertThat(listOf(executor.corePoolSize, executor.maxPoolSize, executor.queueCapacity))
                .containsExactly(1, 1, 200)
            assertThat(executor.threadNamePrefix).isEqualTo("auth-observe-")
        }
    }

    @Test
    fun `관측 실행기는 형식만으로 주입되지 않아 Boot applicationTaskExecutor와 TaskDecorator 하나가 그대로다`() {
        contextRunner.run { context ->
            assertThat(context.getBean(TaskExecutor::class.java)).isSameAs(context.getBean("applicationTaskExecutor"))
            assertThat(context.getBeansOfType(TaskDecorator::class.java).values).containsExactly(MdcTaskDecorator)
        }
    }

    @Test
    fun `관측 실행기에 맡긴 작업은 실행기 스레드에서 제출 시점 MDC를 본다`() {
        contextRunner.run { context ->
            val executor = context.getBean(EXECUTOR_BEAN_NAME, TaskExecutor::class.java)
            MDC.put(REQUEST_ID_KEY, "abc-123")

            val seen = CompletableFuture<Pair<String, String?>>()
            executor.execute { seen.complete(Thread.currentThread().name to MDC.get(REQUEST_ID_KEY)) }

            assertThat(seen.get(5, TimeUnit.SECONDS)).isEqualTo("auth-observe-1" to "abc-123")
        }
    }

    @Test
    fun `스레드와 큐가 모두 차면 예외 없이 작업을 버리고 WARN 한 줄만 남긴다`() {
        val release = CountDownLatch(1)
        val executor = AuthObservationAsyncConfig.observationExecutor(1, 1).apply { initialize() }
        try {
            executor.execute { release.await(5, TimeUnit.SECONDS) }
            executor.execute(NOTHING)
            assertThat(warningsWhileSubmitting(executor)).singleElement().asString().contains("버립니다", "queueCapacity=1")
        } finally {
            ExecutorDrain.releaseAndShutdown(executor, release, Duration.ofSeconds(5))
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

    private fun assertDropsAfterShutdown(executor: ThreadPoolTaskExecutor) {
        val ran = CountDownLatch(1)
        val task = Runnable { ran.countDown() }
        LogCapture(AuthObservationAsyncConfig::class.java).use { logs ->
            assertDoesNotThrow { executor.execute(task) }
            assertThat(logs.messages(Level.WARN)).isEmpty()
            assertThat(logs.messages(Level.INFO)).singleElement().asString().contains("종료 중", "버립니다")
        }
        assertThat(executor.threadPoolExecutor.isShutdown).isTrue()
        assertThat(ran.await(200, TimeUnit.MILLISECONDS)).isFalse()
    }

    private fun warningsWhileSubmitting(executor: TaskExecutor): List<String> =
        LogCapture(AuthObservationAsyncConfig::class.java).use { logs ->
            assertDoesNotThrow { executor.execute(NOTHING) }
            assertThat(logs.messages(Level.INFO)).isEmpty()
            logs.messages(Level.WARN)
        }

    private companion object {
        val NOTHING = Runnable { }
    }
}
