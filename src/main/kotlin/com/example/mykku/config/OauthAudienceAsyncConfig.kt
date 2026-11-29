package com.example.mykku.config

import com.example.mykku.auth.config.OauthAudienceProperties
import com.example.mykku.common.logging.MdcTaskDecorator
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor

@Configuration
class OauthAudienceAsyncConfig {

    private val log = LoggerFactory.getLogger(javaClass)

    @Bean(name = [EXECUTOR_BEAN_NAME], defaultCandidate = false)
    fun oauthAudienceObserverExecutor(properties: OauthAudienceProperties): ThreadPoolTaskExecutor {
        val threads = properties.effectiveObserverThreads()
        val queueCapacity = properties.effectiveObserverQueueCapacity()
        val executor = ThreadPoolTaskExecutor()
        executor.corePoolSize = threads
        executor.maxPoolSize = threads
        executor.queueCapacity = queueCapacity
        executor.setThreadNamePrefix(THREAD_NAME_PREFIX)
        executor.setRejectedExecutionHandler { _, _ -> log.warn(DROPPED, queueCapacity) }
        executor.setTaskDecorator(MdcTaskDecorator)
        return executor
    }

    companion object {
        const val EXECUTOR_BEAN_NAME = "oauthAudienceObserverExecutor"
        const val THREAD_NAME_PREFIX = "oauth-audience-"
        private const val DROPPED = "OAuth 발급 대상 관찰 큐가 가득 차 관찰 작업을 버립니다: queueCapacity={}"
    }
}
