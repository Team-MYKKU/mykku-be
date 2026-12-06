package com.example.mykku.config

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.core.task.SyncTaskExecutor
import org.springframework.core.task.TaskExecutor

@TestConfiguration
class TestAsyncConfig {

    @Bean(name = ["applicationTaskExecutor", "taskExecutor"])
    fun applicationTaskExecutor(): TaskExecutor = SyncTaskExecutor()

    @Bean(name = ["titleAwardExecutor"], defaultCandidate = false)
    fun titleAwardExecutor(): TaskExecutor = SyncTaskExecutor()

    @Bean(name = [ImageCompensationAsyncConfig.EXECUTOR_BEAN_NAME], defaultCandidate = false)
    fun imageCompensationExecutor(): TaskExecutor = SyncTaskExecutor()

    @Bean(name = [NotificationAsyncConfig.EXECUTOR_BEAN_NAME], defaultCandidate = false)
    fun notificationExecutor(): TaskExecutor = SyncTaskExecutor()
}
