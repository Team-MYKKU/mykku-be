package com.example.mykku.common.observation

import com.example.mykku.common.redis.LimitRedisClient
import com.example.mykku.email.adapter.input.web.EmailAuthLimitControllerTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.redisson.api.RedissonClient
import org.redisson.client.codec.StringCodec
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.task.TaskExecutor
import org.springframework.test.util.ReflectionTestUtils
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

abstract class AuthObservationTestSupport : EmailAuthLimitControllerTestSupport() {

    override val enforced: Boolean = false

    @Autowired
    private lateinit var authObservationTasks: AuthObservationTasks

    @Autowired
    private lateinit var observedLimitRedisClient: LimitRedisClient

    private lateinit var realExecutor: TaskExecutor

    protected lateinit var observationTasks: TrackingTaskExecutor

    @BeforeEach
    fun trackObservationTasks() {
        realExecutor = ReflectionTestUtils.getField(authObservationTasks, EXECUTOR_FIELD) as TaskExecutor
        observationTasks = TrackingTaskExecutor(realExecutor)
        ReflectionTestUtils.setField(authObservationTasks, EXECUTOR_FIELD, observationTasks)
    }

    @AfterEach
    fun restoreObservationExecutor() {
        try {
            awaitObservationIdle()
        } finally {
            ReflectionTestUtils.setField(authObservationTasks, EXECUTOR_FIELD, realExecutor)
        }
    }

    protected fun awaitObservationIdle() {
        await().atMost(IDLE_TIMEOUT).until { observationTasks.idle }
    }

    protected fun <T> withObservationExecutor(replacement: TaskExecutor, block: () -> T): T {
        ReflectionTestUtils.setField(authObservationTasks, EXECUTOR_FIELD, replacement)
        try {
            return block()
        } finally {
            ReflectionTestUtils.setField(authObservationTasks, EXECUTOR_FIELD, observationTasks)
        }
    }

    protected fun <T> withLimitRedisCallers(callers: MutableList<String>, block: () -> T): T {
        val original = ReflectionTestUtils.getField(observedLimitRedisClient, REDISSON_FIELD) as RedissonClient
        ReflectionTestUtils.setField(observedLimitRedisClient, REDISSON_FIELD, recordingCallers(original, callers))
        try {
            return block()
        } finally {
            ReflectionTestUtils.setField(observedLimitRedisClient, REDISSON_FIELD, original)
        }
    }

    protected fun recordingCallers(delegate: RedissonClient, callers: MutableList<String>): RedissonClient =
        Proxy.newProxyInstance(
            RedissonClient::class.java.classLoader,
            arrayOf(RedissonClient::class.java),
            CallerRecorder(delegate, callers)
        ) as RedissonClient

    protected fun keysMatching(pattern: String): List<String> = redissonClient.keys.getKeysByPattern(pattern).toList()

    protected fun stringValue(key: String): String? = redissonClient.getBucket<String>(key, StringCodec.INSTANCE).get()

    protected fun timed(maxElapsed: Duration, call: () -> Unit) {
        val started = System.nanoTime()
        call()
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(maxElapsed)
    }

    class TrackingTaskExecutor(private val delegate: TaskExecutor) : TaskExecutor {
        private val submittedCount = AtomicInteger()
        private val finishedCount = AtomicInteger()

        val submitted: Int
            get() = submittedCount.get()

        val idle: Boolean
            get() = submittedCount.get() == finishedCount.get()

        override fun execute(task: Runnable) {
            submittedCount.incrementAndGet()
            delegate.execute {
                try {
                    task.run()
                } finally {
                    finishedCount.incrementAndGet()
                }
            }
        }
    }

    private class CallerRecorder(
        private val delegate: RedissonClient,
        private val callers: MutableList<String>
    ) : InvocationHandler {
        override fun invoke(proxy: Any, method: Method, args: Array<out Any?>?): Any? {
            callers.add(Thread.currentThread().name)
            return try {
                method.invoke(delegate, *(args ?: emptyArray()))
            } catch (exception: InvocationTargetException) {
                throw exception.targetException
            }
        }
    }

    protected companion object {
        const val MARKER_KEYS = "email-auth:signup-verified:*"
        const val OBSERVATION_THREAD_PREFIX = "auth-observe-"
        val BUDGET: Duration = Duration.ofSeconds(1)
        val SLACK: Duration = Duration.ofSeconds(1)
        val SHORT_TIMEOUT: Duration = Duration.ofMillis(300)
        val SILENT_TIMEOUT: Duration = Duration.ofSeconds(30)
        private val IDLE_TIMEOUT: Duration = Duration.ofSeconds(15)
        private const val EXECUTOR_FIELD = "executor"
        private const val REDISSON_FIELD = "redisson"
    }
}
