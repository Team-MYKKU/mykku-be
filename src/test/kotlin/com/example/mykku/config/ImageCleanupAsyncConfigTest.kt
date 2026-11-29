package com.example.mykku.config

import com.example.mykku.config.ImageCleanupAsyncConfig.Companion.EXECUTOR_BEAN_NAME
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.BeanFactoryAnnotationUtils
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.core.task.TaskExecutor
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@DisplayName("ImageCleanupAsyncConfig 이미지 정리 실행기")
class ImageCleanupAsyncConfigTest {

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(ImageCleanupAsyncConfig::class.java)
        .withConfiguration(AutoConfigurations.of(TaskExecutionAutoConfiguration::class.java))

    @Test
    @DisplayName("이미지 정리 실행기를 등록해도 Spring Boot 기본 executor가 남고, 한정자 없는 기본 executor는 이 실행기가 아니다")
    fun `기본 executor 유지와 한정자 해석`() {
        contextRunner.run { context ->
            val imageCleanupExecutor = context.getBean(EXECUTOR_BEAN_NAME)
            val qualified = BeanFactoryAnnotationUtils.qualifiedBeanOfType(
                context.beanFactory,
                TaskExecutor::class.java,
                EXECUTOR_BEAN_NAME
            )

            assertThat(context).hasBean("applicationTaskExecutor")
            assertThat(context.getBean(TaskExecutor::class.java)).isNotSameAs(imageCleanupExecutor)
            assertThat(qualified).isSameAs(imageCleanupExecutor)
        }
    }

    @Test
    @DisplayName("풀과 제한된 큐가 모두 차면 넘친 작업을 버리지 않고 맡긴 스레드에서 바로 실행한다")
    fun `포화 - 맡긴 스레드에서 실행`() {
        val executor = initializedExecutor()
        val release = CountDownLatch(1)
        assertThat(executor.queueCapacity).isBetween(1, MAX_BOUNDED_QUEUE)
        repeat(executor.maxPoolSize + executor.queueCapacity) {
            executor.execute { release.await(10, TimeUnit.SECONDS) }
        }

        val ranOn = runAndCaptureThread(executor)

        assertThat(ranOn).isEqualTo(Thread.currentThread().name)
        release.countDown()
        executor.shutdown()
    }

    @Test
    @DisplayName("종료가 시작된 뒤 맡긴 작업도 버리지 않고 맡긴 스레드에서 실행한다")
    fun `종료 시작 뒤 - 맡긴 스레드에서 실행`() {
        val executor = initializedExecutor()
        executor.initiateShutdown()

        val ranOn = runAndCaptureThread(executor)

        assertThat(ranOn).isEqualTo(Thread.currentThread().name)
    }

    @Test
    @DisplayName("실행기를 종료하면 실행 중인 작업과 큐에 남은 작업을 모두 끝낸 뒤 돌아온다")
    fun `종료 - 남은 작업 완료 대기`() {
        val executor = initializedExecutor()
        val done = AtomicInteger()
        repeat(TASKS) { executor.execute(slowTask(done)) }

        executor.shutdown()

        assertThat(done).hasValue(TASKS)
    }

    @Test
    @DisplayName("애플리케이션 컨텍스트를 닫으면 남은 작업을 모두 끝낸 뒤 닫힌다")
    fun `컨텍스트 종료 - 남은 작업 완료 대기`() {
        val done = AtomicInteger()

        contextRunner.run { context ->
            val executor = context.getBean(EXECUTOR_BEAN_NAME, TaskExecutor::class.java)
            repeat(TASKS) { executor.execute(slowTask(done)) }
        }

        assertThat(done).hasValue(TASKS)
    }

    private fun initializedExecutor(): ThreadPoolTaskExecutor {
        return ImageCleanupAsyncConfig().imageCleanupExecutor().apply { initialize() }
    }

    private fun runAndCaptureThread(executor: TaskExecutor): String? {
        val ranOn = AtomicReference<String>()
        executor.execute { ranOn.set(Thread.currentThread().name) }
        return ranOn.get()
    }

    private fun slowTask(done: AtomicInteger): Runnable = Runnable {
        Thread.sleep(SLOW_TASK_MILLIS)
        done.incrementAndGet()
    }

    companion object {
        private const val MAX_BOUNDED_QUEUE = 1_000
        private const val TASKS = 6
        private const val SLOW_TASK_MILLIS = 50L
    }
}
