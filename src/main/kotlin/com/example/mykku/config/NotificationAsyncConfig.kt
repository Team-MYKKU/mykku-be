package com.example.mykku.config

import com.example.mykku.common.logging.MdcTaskDecorator
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.RejectedExecutionHandler
import java.util.concurrent.ThreadPoolExecutor

@Configuration
class NotificationAsyncConfig {

    @Bean(name = [EXECUTOR_BEAN_NAME], defaultCandidate = false)
    @ConditionalOnMissingBean(name = [EXECUTOR_BEAN_NAME])
    fun notificationExecutor(): ThreadPoolTaskExecutor {
        val executor = ThreadPoolTaskExecutor()
        executor.corePoolSize = POOL_SIZE
        executor.maxPoolSize = POOL_SIZE
        executor.queueCapacity = QUEUE_CAPACITY
        executor.setThreadNamePrefix(THREAD_NAME_PREFIX)
        executor.setTaskDecorator(MdcTaskDecorator)
        executor.setRejectedExecutionHandler(DiscardWithLog)
        return executor
    }

    private object DiscardWithLog : RejectedExecutionHandler {
        private val log = LoggerFactory.getLogger(NotificationAsyncConfig::class.java)

        override fun rejectedExecution(task: Runnable, executor: ThreadPoolExecutor) {
            if (executor.isShutdown) log.info(DROPPED_ON_SHUTDOWN) else log.warn(DROPPED_WHEN_FULL, QUEUE_CAPACITY)
        }
    }

    companion object {
        const val EXECUTOR_BEAN_NAME = "notificationExecutor"
        const val THREAD_NAME_PREFIX = "notification-"
        const val POOL_SIZE = 2
        const val QUEUE_CAPACITY = 500
        private const val DROPPED_WHEN_FULL = "알림 실행기 큐가 가득 차 알림 작업을 버립니다: queueCapacity={}"
        private const val DROPPED_ON_SHUTDOWN = "알림 실행기가 종료 중이라 알림 작업을 버립니다"
    }
}
