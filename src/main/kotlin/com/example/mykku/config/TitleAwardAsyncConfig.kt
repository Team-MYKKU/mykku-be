package com.example.mykku.config

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.event.TitleAwardTask
import com.example.mykku.common.logging.MdcPropagatingRunnable
import com.example.mykku.common.logging.MdcTaskDecorator
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.task.TaskExecutor
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor

@Configuration
class TitleAwardAsyncConfig {

    companion object {
        private const val QUEUE_CAPACITY = 500
        private const val THREAD_NAME_PREFIX = "title-award-"
        private const val QUEUE_SATURATED = "칭호 부여 작업 큐가 포화되어 작업을 폐기했습니다: queueCapacity={}"
        private const val ACTIVITY_DISCARDED = "$QUEUE_SATURATED, memberId={}, activityType={}"
    }

    private val log = LoggerFactory.getLogger(javaClass)

    @Bean(name = ["titleAwardExecutor"], defaultCandidate = false)
    @ConditionalOnMissingBean(name = ["titleAwardExecutor"])
    fun titleAwardExecutor(): TaskExecutor {
        val executor = ThreadPoolTaskExecutor()
        executor.corePoolSize = 1
        executor.maxPoolSize = 1
        executor.queueCapacity = QUEUE_CAPACITY
        executor.setThreadNamePrefix(THREAD_NAME_PREFIX)
        executor.setRejectedExecutionHandler { task, _ -> logRejection(task) }
        executor.setTaskDecorator(MdcTaskDecorator)
        executor.initialize()
        return executor
    }

    private fun logRejection(task: Runnable) {
        val event = discardedActivity(task)
        if (event == null) {
            log.error(QUEUE_SATURATED, QUEUE_CAPACITY)
            return
        }
        log.error(ACTIVITY_DISCARDED, QUEUE_CAPACITY, event.memberId, event.activityType)
    }

    private fun discardedActivity(task: Runnable): ActivityEvent? {
        val submitted = (task as? MdcPropagatingRunnable)?.delegate ?: task
        return (submitted as? TitleAwardTask)?.event
    }
}
