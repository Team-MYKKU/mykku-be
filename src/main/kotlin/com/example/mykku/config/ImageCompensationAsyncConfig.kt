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
class ImageCompensationAsyncConfig {

    @Bean(name = [EXECUTOR_BEAN_NAME], defaultCandidate = false)
    @ConditionalOnMissingBean(name = [EXECUTOR_BEAN_NAME])
    fun imageCompensationExecutor(): ThreadPoolTaskExecutor = ThreadPoolTaskExecutor().apply {
        corePoolSize = POOL_SIZE
        maxPoolSize = POOL_SIZE
        queueCapacity = QUEUE_CAPACITY
        setThreadNamePrefix(THREAD_NAME_PREFIX)
        setRejectedExecutionHandler(DiscardCompensation)
        setTaskDecorator(MdcTaskDecorator)
        setWaitForTasksToCompleteOnShutdown(true)
        setAwaitTerminationSeconds(AWAIT_TERMINATION_SECONDS)
    }

    private object DiscardCompensation : RejectedExecutionHandler {
        private val log = LoggerFactory.getLogger(ImageCompensationAsyncConfig::class.java)

        override fun rejectedExecution(task: Runnable, executor: ThreadPoolExecutor) {
            if (executor.isShutdown) log.info(DROPPED_ON_SHUTDOWN) else log.warn(DROPPED_WHEN_FULL, QUEUE_CAPACITY)
        }
    }

    companion object {
        const val EXECUTOR_BEAN_NAME = "imageCompensationExecutor"
        const val THREAD_NAME_PREFIX = "image-compensation-"
        const val POOL_SIZE = 1
        const val QUEUE_CAPACITY = 100
        private const val AWAIT_TERMINATION_SECONDS = 20
        private const val DROPPED_WHEN_FULL = "이미지 보상 삭제 실행기 큐가 가득 차 보상 삭제를 버립니다: queueCapacity={}"
        private const val DROPPED_ON_SHUTDOWN = "이미지 보상 삭제 실행기가 종료 중이라 보상 삭제를 버립니다"
    }
}
