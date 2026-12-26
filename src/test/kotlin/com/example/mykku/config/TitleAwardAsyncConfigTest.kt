package com.example.mykku.config

import ch.qos.logback.classic.Level
import com.example.mykku.util.ExecutorDrain
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import com.example.mykku.achievement.application.dto.RecordedActivity
import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.event.RecordedActivityRetryTask
import com.example.mykku.achievement.application.event.TitleAwardTask
import com.example.mykku.achievement.domain.vo.ActivityType
import org.awaitility.Awaitility.await
import org.springframework.beans.factory.config.BeanDefinitionCustomizer
import org.springframework.beans.factory.DisposableBean
import org.springframework.beans.factory.annotation.BeanFactoryAnnotationUtils
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration
import org.springframework.boot.test.context.assertj.AssertableApplicationContext
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.core.task.TaskExecutor
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.Supplier

@DisplayName("TitleAwardAsyncConfig 배선 테스트")
class TitleAwardAsyncConfigTest {

    companion object {
        private const val TITLE_AWARD_EXECUTOR = "titleAwardExecutor"
        private const val QUEUED_TASKS = 500
        private const val QUEUED_ON_SHUTDOWN = 3
        private const val SATURATED = "칭호 부여 작업 큐가 포화되어 작업을 폐기했습니다: queueCapacity=500"
        private const val ENTITY_MANAGER_FACTORY = "entityManagerFactory"
        private const val DATA_SOURCE = "dataSource"
        private const val DRAIN_TIMED_OUT = "종료 대기 시간 안에 끝내지 못한 칭호 부여 작업을 멈춥니다. " +
            "아웃박스 행이 남은 활동은 다음 기동 뒤 주기 작업이 다시 처리합니다: drainTimeoutMillis=200, cancelledTasks=3"
        private const val DEPENDENT = "titleAwardExecutorUser"
        private const val SHUTDOWN_DEFERRED = "칭호 부여 실행기가 종료 중이라 작업을 아웃박스 재처리로 미뤘습니다: " +
            "queueCapacity=500, memberId=7, activityType=LIKE_PRESS, outboxId=41"
        private const val SHUTDOWN_DISCARDED = "칭호 부여 실행기가 종료 중이라 작업을 폐기했습니다: " +
            "queueCapacity=500, memberId=8, activityType=FEED_UPLOAD"
        private const val RETRY_DEFERRED = "칭호 부여 작업 큐가 포화되어 처리하지 못한 활동의 재처리 묶음을 다음 주기로 미뤘습니다: " +
            "queueCapacity=500, count=2"
        private val RECORDED = ActivityEvent(7L, ActivityType.LIKE_PRESS, outboxId = 41L)
        private val MEMORY_ONLY = ActivityEvent(8L, ActivityType.FEED_UPLOAD)
        private val RETRY_ROW = RecordedActivity(11L, 9L, ActivityType.COMMENT_CREATE)
        private const val SPRING_AWAIT_TIMED_OUT =
            "Timed out while waiting for executor 'titleAwardExecutor' to terminate"
        private val TIMEOUT: Duration = Duration.ofSeconds(30)
    }

    private val closedBeans = CopyOnWriteArrayList<String>()

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(TitleAwardAsyncConfig::class.java)
        .withConfiguration(AutoConfigurations.of(TaskExecutionAutoConfiguration::class.java))
        .withBean(ENTITY_MANAGER_FACTORY, ClosedBean::class.java, closedBean(ENTITY_MANAGER_FACTORY))
        .withBean(DATA_SOURCE, ClosedBean::class.java, closedBean(DATA_SOURCE))
        .withBean(DEPENDENT, ClosedBean::class.java, closedBean(DEPENDENT), dependsOnTitleAwardExecutor())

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
        "실행 1개와 대기 500개가 찬 뒤 502번째 제출은 예외 없이 돌아오고 ERROR 한 줄을 남기며 수락된 501개가 다 끝난 뒤에도 " +
            "이 실행기에서는 실행되지 않는다. 아웃박스 행이 있는 활동은 이 뒤 주기 작업이 다시 처리한다 (TEST-088, BUG-05)"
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

    @Test
    @DisplayName(
        "종료를 시작한 뒤에도 대기 중이던 작업은 빈 파괴보다 앞선 생명주기 정지 단계에서 종료 대기 시간 안에 모두 실행되고, " +
            "그 뒤에야 실행기를 쓰는 빈·entityManagerFactory·dataSource를 닫는다 (BUG-05 종료 드레인)"
    )
    fun drainsQueuedTasksBeforeClosingPersistenceBeans() {
        contextRunner.withPropertyValues("achievement.activity-outbox.drain-timeout=20s").run { context ->
            val executor = titleAwardThreadPool(context)
            val release = blockedThread(executor)
            repeat(QUEUED_ON_SHUTDOWN) { index -> executor.execute { closedBeans.add("task-$index") } }

            val closing = CompletableFuture.runAsync { context.close() }
            await().atMost(TIMEOUT).until { executor.threadPoolExecutor.isShutdown }
            release.countDown()
            closing.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS)

            assertThat(closedBeans.take(QUEUED_ON_SHUTDOWN)).containsExactly("task-0", "task-1", "task-2")
            assertThat(closedBeans.drop(QUEUED_ON_SHUTDOWN))
                .containsExactlyInAnyOrder(DEPENDENT, ENTITY_MANAGER_FACTORY, DATA_SOURCE)
        }
    }

    @Test
    @DisplayName(
        "칭호 실행기 빈은 entityManagerFactory·dataSource에 기대도록(@DependsOn) 등록돼, 생명주기 정지 없이 빈만 " +
            "파괴되는 종료에서도 두 빈보다 먼저 닫힌다 (BUG-05 종료 드레인)"
    )
    fun titleAwardExecutorDependsOnPersistenceBeans() {
        contextRunner.run { context ->
            assertThat(context.beanFactory.getDependenciesForBean(TITLE_AWARD_EXECUTOR))
                .contains(ENTITY_MANAGER_FACTORY, DATA_SOURCE)
        }
    }

    @Test
    @DisplayName(
        "종료를 시작한 뒤 넘긴 활동은 '종료 중이라' 문구로 남긴다. 아웃박스 행이 있으면 WARN(재처리 대기), 없으면 지금처럼 " +
            "ERROR(폐기)다 (BUG-05)"
    )
    fun logsRejectionWhileShuttingDown() {
        contextRunner.run { context ->
            val executor = titleAwardThreadPool(context)
            executor.threadPoolExecutor.shutdown()

            val logs = LogCapture(TitleAwardAsyncConfig::class.java).use { logs ->
                listOf(RECORDED, MEMORY_ONLY).forEach { event -> executor.execute(TitleAwardTask(event) {}) }
                logs.messages(Level.WARN) to logs.messages(Level.ERROR)
            }

            assertThat(logs.first).containsExactly(SHUTDOWN_DEFERRED)
            assertThat(logs.second).containsExactly(SHUTDOWN_DISCARDED)
        }
    }

    @Test
    @DisplayName("실행 1·대기 500이 찬 뒤 넘긴 재처리 묶음은 WARN 한 줄(묶음 건수)로 다음 주기에 맡긴다 (BUG-05)")
    fun defersRetryBatchBeyondRunningAndQueuedTasks() {
        contextRunner.run { context ->
            val executor = titleAwardThreadPool(context)
            val saturated = SaturatedExecutor(executor, QUEUED_TASKS)
            val batch = RecordedActivityRetryTask(listOf(RETRY_ROW, RETRY_ROW.copy(id = 12L))) {}

            val warnings = saturated.whileFull { warningsWhileSubmitting(executor, batch) }

            assertThat(warnings).containsExactly(RETRY_DEFERRED)
        }
    }

    @Test
    @DisplayName(
        "종료 대기 시간을 넘기면 남은 대기 작업을 실행하지 않고 멈추며, Spring의 대기 초과 WARN 뒤에 WARN 한 줄로 대기 시간과 " +
            "멈춘 작업 수를 남기고, 그 뒤에 entityManagerFactory·dataSource 빈을 닫는다 (BUG-05 종료 드레인)"
    )
    fun cancelsQueuedTasksAfterDrainTimeout() {
        contextRunner.withPropertyValues("achievement.activity-outbox.drain-timeout=200ms").run { context ->
            val executor = titleAwardThreadPool(context)
            blockedThread(executor)
            repeat(QUEUED_ON_SHUTDOWN) { index -> executor.execute { closedBeans.add("task-$index") } }

            val warnings = LogCapture(TitleAwardAsyncConfig::class.java).use { logs ->
                context.close()
                logs.messages(Level.WARN)
            }

            assertThat(warnings).containsExactly(SPRING_AWAIT_TIMED_OUT, DRAIN_TIMED_OUT)
            assertThat(closedBeans).containsExactlyInAnyOrder(DEPENDENT, ENTITY_MANAGER_FACTORY, DATA_SOURCE)
        }
    }

    private fun closedBean(name: String): Supplier<ClosedBean> = Supplier { ClosedBean(name, closedBeans) }

    private fun dependsOnTitleAwardExecutor(): BeanDefinitionCustomizer =
        BeanDefinitionCustomizer { it.setDependsOn(TITLE_AWARD_EXECUTOR) }

    private fun blockedThread(executor: ThreadPoolTaskExecutor): CountDownLatch {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        executor.execute {
            started.countDown()
            runCatching { release.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS) }
        }
        check(started.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS))
        return release
    }

    private fun warningsWhileSubmitting(executor: TaskExecutor, task: Runnable): List<String> =
        LogCapture(TitleAwardAsyncConfig::class.java).use { logs ->
            executor.execute(task)
            logs.messages(Level.WARN)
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

    private class ClosedBean(private val name: String, private val closed: MutableList<String>) : DisposableBean {
        override fun destroy() {
            closed.add(name)
        }
    }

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
