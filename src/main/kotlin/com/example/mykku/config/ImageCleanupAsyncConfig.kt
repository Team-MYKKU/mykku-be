package com.example.mykku.config

import com.example.mykku.common.logging.MdcTaskDecorator
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.RejectedExecutionHandler
import java.util.concurrent.ThreadPoolExecutor

@Configuration
class ImageCleanupAsyncConfig {

    @Bean(name = [EXECUTOR_BEAN_NAME], defaultCandidate = false)
    fun imageCleanupExecutor(): ThreadPoolTaskExecutor {
        val executor = ThreadPoolTaskExecutor()
        executor.corePoolSize = POOL_SIZE
        executor.maxPoolSize = POOL_SIZE
        executor.queueCapacity = QUEUE_CAPACITY
        executor.setThreadNamePrefix(THREAD_NAME_PREFIX)
        executor.setRejectedExecutionHandler(RunOnSubmittingThread)
        executor.setTaskDecorator(MdcTaskDecorator)
        executor.setWaitForTasksToCompleteOnShutdown(true)
        executor.setAwaitTerminationSeconds(AWAIT_TERMINATION_SECONDS)
        return executor
    }

    private object RunOnSubmittingThread : RejectedExecutionHandler {
        private val log = LoggerFactory.getLogger(ImageCleanupAsyncConfig::class.java)

        override fun rejectedExecution(task: Runnable, executor: ThreadPoolExecutor) {
            log.warn("이미지 정리 실행기가 가득 찼거나 종료 중이라 맡긴 스레드에서 바로 지웁니다: queueCapacity={}", QUEUE_CAPACITY)
            task.run()
        }
    }

    companion object {
        const val EXECUTOR_BEAN_NAME = "imageCleanupExecutor"
        const val THREAD_NAME_PREFIX = "image-cleanup-"
        private const val POOL_SIZE = 2
        private const val QUEUE_CAPACITY = 100
        private const val AWAIT_TERMINATION_SECONDS = 20
    }
}
