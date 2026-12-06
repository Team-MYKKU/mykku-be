package com.example.mykku.config

import ch.qos.logback.classic.Level
import com.example.mykku.util.ExecutorDrain
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.springframework.beans.factory.annotation.BeanFactoryAnnotationUtils
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration
import org.springframework.boot.test.context.assertj.AssertableApplicationContext
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.core.task.TaskExecutor
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@DisplayName("TitleAwardAsyncConfig 배선 테스트")
class TitleAwardAsyncConfigTest {

    companion object {
        private const val TITLE_AWARD_EXECUTOR = "titleAwardExecutor"
        private const val QUEUED_TASKS = 500
        private const val SATURATED = "칭호 부여 작업 큐가 포화되어 작업을 폐기했습니다: queueCapacity=500"
        private val TIMEOUT: Duration = Duration.ofSeconds(30)
    }

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(TitleAwardAsyncConfig::class.java)
        .withConfiguration(AutoConfigurations.of(TaskExecutionAutoConfiguration::class.java))

    @Test
    @DisplayName("칭호 전용 executor를 등록해도 Spring Boot 기본 executor 자동 설정이 유지된다")
    fun keepsBootDefaultTaskExecutorAutoConfiguration() {
        contextRunner.run { context ->
            assertThat(context).hasBean("applicationTaskExecutor")
            assertThat(context).hasBean(TITLE_AWARD_EXECUTOR)
        }
    }

    @Test
    @DisplayName("한정자 없는 @Async가 해석하는 기본 executor는 칭호 전용 executor가 아니다")
    fun defaultAsyncExecutorIsNotTitleAwardExecutor() {
        contextRunner.run { context ->
            assertThat(defaultAsyncExecutor(context)).isNotSameAs(titleAwardExecutor(context))
        }
    }

    @Test
    @DisplayName("@Async 한정자 해석 경로가 칭호 전용 executor를 찾는다")
    fun asyncQualifierResolvesTitleAwardExecutor() {
        contextRunner.run { context ->
            val resolved = BeanFactoryAnnotationUtils.qualifiedBeanOfType(
                context.beanFactory,
                Executor::class.java,
                TITLE_AWARD_EXECUTOR
            )

            assertThat(resolved).isSameAs(titleAwardExecutor(context))
        }
    }

    @Test
    @DisplayName("현재 동작: 칭호 전용 executor는 코어·최대 스레드가 1이라 한 회원의 활동도 제출 순서대로 하나씩 처리한다 (TEST-001)")
    fun titleAwardExecutorRunsOnSingleThread() {
        contextRunner.run { context ->
            val executor = titleAwardThreadPool(context)

            assertThat(listOf(executor.corePoolSize, executor.maxPoolSize)).containsExactly(1, 1)
        }
    }

    @Test
    @DisplayName(
        "현재 동작: 실행 1개와 대기 500개가 찬 뒤 502번째 제출은 예외 없이 돌아오고 ERROR 한 줄을 남기며 " +
            "수락된 501개가 다 끝난 뒤에도 실행되지 않는다 (TEST-088)"
    )
    fun discardsSubmissionBeyondRunningAndQueuedTasks() {
        contextRunner.run { context ->
            val executor = titleAwardThreadPool(context)
            val saturated = SaturatedExecutor(executor, QUEUED_TASKS)
            val discardedRan = AtomicBoolean()

            val errors = saturated.whileFull { errorsWhileSubmitting(executor) { discardedRan.set(true) } }

            assertThat(saturated.acceptedAllRan).isTrue()
            ExecutorDrain.await(executor, TIMEOUT)
            assertThat(discardedRan).isFalse()
            assertThat(errors).containsExactly(SATURATED)
        }
    }

    private fun errorsWhileSubmitting(executor: TaskExecutor, task: Runnable): List<String> =
        LogCapture(TitleAwardAsyncConfig::class.java).use { logs ->
            assertDoesNotThrow { executor.execute(task) }
            logs.messages(Level.ERROR)
        }

    private fun titleAwardThreadPool(context: AssertableApplicationContext): ThreadPoolTaskExecutor =
        context.getBean(TITLE_AWARD_EXECUTOR, ThreadPoolTaskExecutor::class.java)

    private fun defaultAsyncExecutor(context: AssertableApplicationContext): TaskExecutor =
        context.getBean(TaskExecutor::class.java)

    private fun titleAwardExecutor(context: AssertableApplicationContext): TaskExecutor =
        context.getBean(TITLE_AWARD_EXECUTOR, TaskExecutor::class.java)

    private class SaturatedExecutor(private val executor: TaskExecutor, private val queued: Int) {

        private val release = CountDownLatch(1)
        private val accepted = CountDownLatch(queued + 1)

        var acceptedAllRan = false
            private set

        fun <T> whileFull(action: () -> T): T {
            try {
                executor.execute { runAfterRelease() }
                repeat(queued) { executor.execute { accepted.countDown() } }
                return action()
            } finally {
                release.countDown()
                acceptedAllRan = accepted.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
            }
        }

        private fun runAfterRelease() {
            runCatching { release.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS) }
            accepted.countDown()
        }
    }
}
