package com.example.mykku.config

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.event.RecordedActivityRetryTask
import com.example.mykku.achievement.application.event.TitleAwardTask
import com.example.mykku.achievement.config.ActivityOutboxProperties
import com.example.mykku.common.logging.MdcPropagatingRunnable
import com.example.mykku.common.logging.MdcTaskDecorator
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.DependsOn
import org.springframework.core.task.TaskExecutor
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.atomic.AtomicBoolean

@Configuration
@EnableConfigurationProperties(ActivityOutboxProperties::class)
class TitleAwardAsyncConfig {

    companion object {
        private const val QUEUE_CAPACITY = 500
        private const val THREAD_NAME_PREFIX = "title-award-"
        private const val QUEUE_FULL = "칭호 부여 작업 큐가 포화되어"
        private const val SHUTTING_DOWN = "칭호 부여 실행기가 종료 중이라"
        private const val DISCARDED = "{} 작업을 폐기했습니다: queueCapacity={}"
        private const val ACTIVITY_DISCARDED = "$DISCARDED, memberId={}, activityType={}"
        private const val ACTIVITY_DEFERRED =
            "{} 작업을 아웃박스 재처리로 미뤘습니다: queueCapacity={}, memberId={}, activityType={}, outboxId={}"
        private const val RETRY_DEFERRED = "{} 처리하지 못한 활동의 재처리 묶음을 다음 주기로 미뤘습니다: queueCapacity={}, count={}"
        private const val DRAIN_TIMED_OUT = "종료 대기 시간 안에 끝내지 못한 칭호 부여 작업을 멈춥니다. " +
            "아웃박스 행이 남은 활동은 다음 기동 뒤 주기 작업이 다시 처리합니다: drainTimeoutMillis={}, cancelledTasks={}"
    }

    private val log = LoggerFactory.getLogger(javaClass)

    @Bean(name = ["titleAwardExecutor"], defaultCandidate = false)
    @ConditionalOnMissingBean(name = ["titleAwardExecutor"])
    @DependsOn("entityManagerFactory", "dataSource")
    fun titleAwardExecutor(properties: ActivityOutboxProperties): TaskExecutor {
        val executor = DrainingTaskExecutor(properties.effectiveDrainTimeout().toMillis())
        executor.corePoolSize = 1
        executor.maxPoolSize = 1
        executor.queueCapacity = QUEUE_CAPACITY
        executor.setThreadNamePrefix(THREAD_NAME_PREFIX)
        executor.setRejectedExecutionHandler { task, pool -> logRejection(task, pool) }
        executor.setTaskDecorator(MdcTaskDecorator)
        executor.initialize()
        return executor
    }

    private fun logRejection(task: Runnable, pool: ThreadPoolExecutor) {
        val reason = if (pool.isShutdown) SHUTTING_DOWN else QUEUE_FULL
        when (val submitted = (task as? MdcPropagatingRunnable)?.delegate ?: task) {
            is TitleAwardTask -> logRejectedActivity(reason, submitted.event)
            is RecordedActivityRetryTask -> log.warn(RETRY_DEFERRED, reason, QUEUE_CAPACITY, submitted.activities.size)
            else -> log.error(DISCARDED, reason, QUEUE_CAPACITY)
        }
    }

    private fun logRejectedActivity(reason: String, event: ActivityEvent) {
        if (event.outboxId == null) {
            log.error(ACTIVITY_DISCARDED, reason, QUEUE_CAPACITY, event.memberPk, event.activityType)
            return
        }
        log.warn(ACTIVITY_DEFERRED, reason, QUEUE_CAPACITY, event.memberPk, event.activityType, event.outboxId)
    }

    private inner class DrainingTaskExecutor(private val drainTimeoutMillis: Long) : ThreadPoolTaskExecutor() {

        private val drained = AtomicBoolean()

        init {
            setWaitForTasksToCompleteOnShutdown(true)
            setAwaitTerminationMillis(drainTimeoutMillis)
        }

        override fun stop(callback: Runnable) {
            shutdown()
            callback.run()
        }

        override fun shutdown() {
            if (!drained.compareAndSet(false, true)) return
            super.shutdown()
            if (threadPoolExecutor.isTerminated) return
            log.warn(DRAIN_TIMED_OUT, drainTimeoutMillis, threadPoolExecutor.shutdownNow().size)
        }
    }
}
