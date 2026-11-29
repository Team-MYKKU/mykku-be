package com.example.mykku.config

import com.example.mykku.common.logging.MdcTaskDecorator
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.task.TaskDecorator
import org.springframework.scheduling.annotation.EnableAsync

@Configuration
@EnableAsync
class AsyncConfig {

    @Bean
    fun mdcTaskDecorator(): TaskDecorator = MdcTaskDecorator
}
