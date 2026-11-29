package com.example.mykku.config

import com.example.mykku.common.logging.MdcTaskDecorator
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.RejectedExecutionHandler
import java.util.concurrent.ThreadPoolExecutor

@Configuration
class AuthObservationAsyncConfig {

    @Bean(name = [EXECUTOR_BEAN_NAME], defaultCandidate = false)
    fun authObservationExecutor(): ThreadPoolTaskExecutor = observationExecutor(POOL_SIZE, QUEUE_CAPACITY)

    private class DiscardObservation(private val queueCapacity: Int) : RejectedExecutionHandler {
        private val log = LoggerFactory.getLogger(AuthObservationAsyncConfig::class.java)

        override fun rejectedExecution(task: Runnable, executor: ThreadPoolExecutor) {
            log.warn("인증 관측 실행기가 가득 찼거나 종료 중이라 관측 작업을 버립니다: queueCapacity={}", queueCapacity)
        }
    }

    companion object {
        const val EXECUTOR_BEAN_NAME = "authObservationExecutor"
        const val THREAD_NAME_PREFIX = "auth-observe-"
        const val POOL_SIZE = 2
        const val QUEUE_CAPACITY = 200

        fun observationExecutor(poolSize: Int, queueCapacity: Int): ThreadPoolTaskExecutor =
            ThreadPoolTaskExecutor().apply {
                corePoolSize = poolSize
                maxPoolSize = poolSize
                this.queueCapacity = queueCapacity
                setThreadNamePrefix(THREAD_NAME_PREFIX)
                setRejectedExecutionHandler(DiscardObservation(queueCapacity))
                setTaskDecorator(MdcTaskDecorator)
            }
    }
}
