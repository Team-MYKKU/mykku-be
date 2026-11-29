package com.example.mykku.common.logging

import com.example.mykku.BaseControllerTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationContext
import org.springframework.core.task.TaskDecorator

@DisplayName("애플리케이션 전체의 TaskDecorator 빈은 하나다 - 둘 이상이면 Boot가 applicationTaskExecutor에 붙이지 않는다 (OPS-11)")
class TaskDecoratorBeanTest : BaseControllerTest() {

    @Autowired
    private lateinit var applicationContext: ApplicationContext

    @Test
    fun `TaskDecorator 빈은 MdcTaskDecorator 하나뿐이다`() {
        val decorators = applicationContext.getBeansOfType(TaskDecorator::class.java).values

        assertThat(decorators).containsExactly(MdcTaskDecorator)
    }
}
