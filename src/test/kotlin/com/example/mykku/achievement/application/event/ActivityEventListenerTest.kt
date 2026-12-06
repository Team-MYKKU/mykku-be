package com.example.mykku.achievement.application.event

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.achievement.application.port.input.AwardTitlesUseCase
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.common.logging.RequestLogContext.REQUEST_ID_KEY
import com.example.mykku.config.AsyncConfig
import com.example.mykku.config.TitleAwardAsyncConfig
import com.example.mykku.util.ExecutorDrain
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.slf4j.LoggerFactory
import org.slf4j.MDC
import org.springframework.aop.interceptor.SimpleAsyncUncaughtExceptionHandler
import org.springframework.beans.factory.config.BeanDefinitionCustomizer
import org.springframework.beans.factory.support.AbstractBeanDefinition
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration
import org.springframework.boot.test.context.assertj.AssertableApplicationContext
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.function.Supplier
import ch.qos.logback.classic.Logger as LogbackLogger

@DisplayName("칭호 활동 리스너 - 운영 실행기 배선(AsyncConfig·TitleAwardAsyncConfig)으로 띄운 제출 경로의 현재 동작 (BUG-05 고정)")
class ActivityEventListenerTest {

    private val awards = RecordingAwards()

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(AsyncConfig::class.java, TitleAwardAsyncConfig::class.java)
        .withConfiguration(AutoConfigurations.of(TaskExecutionAutoConfiguration::class.java))
        .withBean(AwardTitlesUseCase::class.java, Supplier<AwardTitlesUseCase> { awards })
        .withBean(ActivityEventListener::class.java)

    @AfterEach
    fun clearMdc() {
        MDC.clear()
    }

    @Test
    @DisplayName("현재 동작: 리스너는 활동을 title-award- 실행기 스레드에 넘기고 그 처리가 끝나기 전에 돌아온다")
    fun handsActivityToTitleAwardThreadWithoutWaiting() {
        contextRunner.run { context ->
            val handledWhenReturned = whileBlocked(FIRST.memberId) {
                listener(context).handleActivityEvent(FIRST)
                awards.handled.toList()
            }
            ExecutorDrain.await(titleAwardExecutor(context), TIMEOUT)

            assertThat(handledWhenReturned).isEmpty()
            assertThat(awards.handled.map { it.event }).containsExactly(FIRST)
            assertThat(awards.handled.single().thread).startsWith(THREAD_PREFIX)
        }
    }

    @Test
    @DisplayName("현재 동작: 칭호 처리 중 예외가 나면 리스너 로거에 ERROR 한 줄(memberId·activityType·예외)만 남기고 다음 활동은 계속 처리한다")
    fun logsFailureAndKeepsProcessingNextActivity() {
        contextRunner.run { context ->
            awards.failOn(FIRST.memberId)

            val errors = LogCapture(ActivityEventListener::class.java).use { logs ->
                listOf(FIRST, SECOND).forEach { listener(context).handleActivityEvent(it) }
                ExecutorDrain.await(titleAwardExecutor(context), TIMEOUT)
                logs.events(Level.ERROR)
            }

            assertThat(errors.map { it.formattedMessage }).containsExactly(FAILURE_LOG)
            assertThat(errors.single().throwableProxy.className).isEqualTo(InjectedAwardFailure::class.java.name)
            assertThat(awards.handled.map { it.event }).containsExactly(SECOND)
        }
    }

    @Test
    @DisplayName(
        "현재 동작: 칭호 처리 중 Exception이 아닌 Error가 나도 @Async 예외 처리기 문구의 ERROR 한 줄(그 Error 포함)이 " +
            "logback에 남고 같은 실행기 스레드가 다음 활동을 계속 처리한다"
    )
    fun errorDuringAwardIsLoggedAndSameThreadKeepsProcessing() {
        contextRunner.run { context ->
            awards.errorOn(FIRST.memberId)

            val errors = RootErrorLog().use { logs ->
                listOf(FIRST, SECOND).forEach { listener(context).handleActivityEvent(it) }
                ExecutorDrain.await(titleAwardExecutor(context), TIMEOUT)
                logs.carrying(InjectedAwardError::class.java)
            }

            assertThat(errors.map { it.loggerName to it.formattedMessage })
                .containsExactly(ASYNC_HANDLER_LOGGER to ASYNC_ERROR_LOG)
            assertThat(awards.handled.map { it.event }).containsExactly(SECOND)
            assertThat(awards.handled.single().thread).isEqualTo("${THREAD_PREFIX}1")
        }
    }

    @Test
    @DisplayName("현재 동작: 리스너로 넘긴 활동은 칭호 실행기 스레드 하나에서 제출 순서대로 처리된다")
    fun processesActivitiesOnOneThreadInSubmissionOrder() {
        contextRunner.run { context ->
            val events = (1L..20L).map { ActivityEvent(it, ActivityType.LIKE_PRESS) }

            events.forEach { listener(context).handleActivityEvent(it) }
            ExecutorDrain.await(titleAwardExecutor(context), TIMEOUT)

            assertThat(awards.handled.map { it.event }).containsExactlyElementsOf(events)
            assertThat(awards.handled.map { it.thread }.distinct()).containsExactly("${THREAD_PREFIX}1")
        }
    }

    @Test
    @DisplayName("현재 동작: 리스너로 넘긴 칭호 처리는 실행기 스레드에서 제출 시점 MDC(요청 ID)를 본다")
    fun awardSeesSubmittingRequestMdc() {
        contextRunner.run { context ->
            MDC.put(REQUEST_ID_KEY, REQUEST_ID)
            listener(context).handleActivityEvent(FIRST)
            MDC.clear()
            ExecutorDrain.await(titleAwardExecutor(context), TIMEOUT)

            assertThat(awards.handled.single().mdc).isEqualTo(mapOf(REQUEST_ID_KEY to REQUEST_ID))
        }
    }

    @Test
    @DisplayName(
        "현재 동작: 실행 1·대기 500이 찬 뒤 리스너로 넘긴 502번째 활동은 예외 없이 버려지고 " +
            "ERROR 한 줄(지금 포화 문구로 시작)을 남기며 수락된 501개가 다 끝난 뒤에도 처리되지 않는다"
    )
    fun discardsActivityBeyondRunningAndQueuedTasks() {
        contextRunner.run { context ->
            val accepted = awards.expect(QUEUED + 1)

            val errors = whileSaturated(listener(context)) { errorsWhileHandling(listener(context), DISCARDED) }

            assertThat(accepted.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue()
            ExecutorDrain.await(titleAwardExecutor(context), TIMEOUT)
            assertThat(errors).singleElement().asString().startsWith(SATURATED_PREFIX)
            assertThat(awards.handled.map { it.event.memberId }).hasSize(QUEUED + 1).doesNotContain(DISCARDED.memberId)
        }
    }

    @Test
    @DisplayName("BUG-05: 포화로 거부된 활동은 MDC 래퍼에 감싸여 거부돼도 ERROR 한 줄에 그 활동의 memberId·activityType이 남는다")
    fun rejectedActivityLogNamesMemberAndActivityType() {
        contextRunner.run { context ->
            val accepted = awards.expect(QUEUED + 1)

            val errors = whileSaturated(listener(context)) { errorsWhileHandling(listener(context), DISCARDED) }

            assertThat(accepted.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue()
            ExecutorDrain.await(titleAwardExecutor(context), TIMEOUT)
            assertThat(errors).containsExactly("$SATURATED_PREFIX, memberId=502, activityType=FANNOTE_VIEW")
            assertThat(awards.handled.map { it.event.memberId }).doesNotContain(DISCARDED.memberId)
        }
    }

    @Test
    @DisplayName(
        "titleAwardExecutor를 Spring TaskExecutor가 아닌 ExecutorService(운영 실행기처럼 기본 후보 아님)로 덮어써도 " +
            "applicationTaskExecutor와 함께 컨텍스트가 뜨고, 리스너는 한정자로 그 실행기를 골라 그 스레드에 활동을 넘긴다 (교차 리뷰 1)"
    )
    fun handsActivityToPlainExecutorServiceOverride() {
        val override = Executors.newSingleThreadExecutor { Thread(it, OVERRIDE_THREAD) }
        try {
            overriddenContextRunner(override).run { context ->
                val accepted = awards.expect(1)
                listener(context).handleActivityEvent(FIRST)

                assertThat(accepted.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue()
                assertThat(context).hasBean(APPLICATION_TASK_EXECUTOR)
                assertThat(context.getBean(TITLE_AWARD_EXECUTOR)).isSameAs(override)
                assertThat(awards.handled.map { it.event to it.thread }).containsExactly(FIRST to OVERRIDE_THREAD)
            }
        } finally {
            override.shutdown()
            check(override.awaitTermination(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS))
        }
    }

    private fun overriddenContextRunner(override: ExecutorService): ApplicationContextRunner =
        contextRunner.withBean(TITLE_AWARD_EXECUTOR, ExecutorService::class.java, Supplier { override }, NOT_DEFAULT)

    private fun <T> whileSaturated(listener: ActivityEventListener, action: () -> T): T =
        whileBlocked(BLOCKER.memberId) {
            listener.handleActivityEvent(BLOCKER)
            repeat(QUEUED) { listener.handleActivityEvent(ActivityEvent(it + 1L, ActivityType.LIKE_PRESS)) }
            action()
        }

    private fun <T> whileBlocked(memberId: Long, action: () -> T): T {
        val release = CountDownLatch(1)
        awards.blockWhile(memberId, release)
        try {
            return action()
        } finally {
            release.countDown()
        }
    }

    private fun errorsWhileHandling(listener: ActivityEventListener, event: ActivityEvent): List<String> =
        LogCapture(TitleAwardAsyncConfig::class.java).use { logs ->
            assertDoesNotThrow { listener.handleActivityEvent(event) }
            logs.messages(Level.ERROR)
        }

    private fun listener(context: AssertableApplicationContext): ActivityEventListener =
        context.getBean(ActivityEventListener::class.java)

    private fun titleAwardExecutor(context: AssertableApplicationContext): ThreadPoolTaskExecutor =
        context.getBean(TITLE_AWARD_EXECUTOR, ThreadPoolTaskExecutor::class.java)

    private data class Handled(val event: ActivityEvent, val thread: String, val mdc: Map<String, String>)

    private class RecordingAwards : AwardTitlesUseCase {

        val handled = CopyOnWriteArrayList<Handled>()
        private val blocked = ConcurrentHashMap<Long, CountDownLatch>()
        private val failing = ConcurrentHashMap.newKeySet<Long>()
        private val erroring = ConcurrentHashMap.newKeySet<Long>()

        @Volatile
        private var expected = CountDownLatch(0)

        fun blockWhile(memberId: Long, release: CountDownLatch) {
            blocked[memberId] = release
        }

        fun failOn(memberId: Long) {
            failing.add(memberId)
        }

        fun errorOn(memberId: Long) {
            erroring.add(memberId)
        }

        fun expect(count: Int): CountDownLatch = CountDownLatch(count).also { expected = it }

        override fun handleActivity(memberId: Long, activityType: ActivityType) {
            blocked[memberId]?.let { release -> runCatching { release.await(BLOCK_SECONDS, TimeUnit.SECONDS) } }
            if (memberId in failing) throw InjectedAwardFailure()
            if (memberId in erroring) throw InjectedAwardError()
            val mdc = MDC.getCopyOfContextMap().orEmpty()
            handled.add(Handled(ActivityEvent(memberId, activityType), Thread.currentThread().name, mdc))
            expected.countDown()
        }
    }

    private class InjectedAwardFailure : RuntimeException()

    private class InjectedAwardError : Error()

    private class RootErrorLog : AutoCloseable {

        private val root = LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME) as LogbackLogger
        private val appender = ListAppender<ILoggingEvent>().apply { start() }

        init {
            root.addAppender(appender)
        }

        fun carrying(type: Class<out Throwable>): List<ILoggingEvent> = synchronized(appender) {
            appender.list.filter { it.level == Level.ERROR && it.throwableProxy?.className == type.name }
        }

        override fun close() {
            root.detachAppender(appender)
        }
    }

    private companion object {
        const val TITLE_AWARD_EXECUTOR = "titleAwardExecutor"
        const val THREAD_PREFIX = "title-award-"
        const val OVERRIDE_THREAD = "override-award-1"
        const val APPLICATION_TASK_EXECUTOR = "applicationTaskExecutor"
        const val QUEUED = 500
        const val BLOCK_SECONDS = 10L
        const val REQUEST_ID = "req-award-1"
        const val FAILURE_LOG = "칭호 부여 처리 실패: memberId=1, activityType=FEED_UPLOAD"
        const val SATURATED_PREFIX = "칭호 부여 작업 큐가 포화되어 작업을 폐기했습니다: queueCapacity=500"
        val TIMEOUT: Duration = Duration.ofSeconds(30)
        val NOT_DEFAULT = BeanDefinitionCustomizer { (it as AbstractBeanDefinition).isDefaultCandidate = false }
        val FIRST = ActivityEvent(1L, ActivityType.FEED_UPLOAD)
        val SECOND = ActivityEvent(2L, ActivityType.COMMENT_CREATE)
        val BLOCKER = ActivityEvent(1000L, ActivityType.FEED_UPLOAD)
        val DISCARDED = ActivityEvent(502L, ActivityType.FANNOTE_VIEW)
        val ASYNC_HANDLER_LOGGER: String = SimpleAsyncUncaughtExceptionHandler::class.java.name
        val ASYNC_ERROR_LOG = "Unexpected exception occurred invoking async method: " +
            ActivityEventListener::class.java.getMethod("handleActivityEvent", ActivityEvent::class.java)
    }
}
