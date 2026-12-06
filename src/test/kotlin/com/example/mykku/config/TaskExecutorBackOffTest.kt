package com.example.mykku.config

import com.example.mykku.auth.config.OauthAudienceProperties
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.BeanFactoryAnnotationUtils
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration
import org.springframework.core.task.TaskExecutor
import java.util.concurrent.Executor

@DisplayName("Boot applicationTaskExecutor 자동 구성 - 이 레포의 전용 실행기 설정을 모두 함께 올려도 물러나지 않는다 (ARCH-14·BUG-22)")
class TaskExecutorBackOffTest {

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(PropertiesConfig::class.java, AsyncConfig::class.java, *EXECUTOR_CONFIGS)
        .withConfiguration(AutoConfigurations.of(TaskExecutionAutoConfiguration::class.java))

    @Test
    fun `전용 실행기를 모두 등록해도 applicationTaskExecutor가 남고 한정자 없는 TaskExecutor 주입은 그 빈이다`() {
        contextRunner.run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context).hasBean("applicationTaskExecutor")
            assertThat(context.getBean(TaskExecutor::class.java)).isSameAs(context.getBean("applicationTaskExecutor"))
        }
    }

    @Test
    fun `전용 실행기는 모두 자기 이름으로 등록돼 @Async 한정자 해석으로 찾는다`() {
        contextRunner.run { context ->
            val resolved = EXECUTOR_NAMES.map {
                BeanFactoryAnnotationUtils.qualifiedBeanOfType(context.beanFactory, Executor::class.java, it)
            }
            val registered = EXECUTOR_NAMES.map { context.getBean(it, Executor::class.java) }

            assertThat(resolved).containsExactlyElementsOf(registered)
            assertThat(resolved).doesNotContain(context.getBean("applicationTaskExecutor", Executor::class.java))
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(OauthAudienceProperties::class)
    class PropertiesConfig

    private companion object {
        val EXECUTOR_CONFIGS: Array<Class<*>> = arrayOf(
            TitleAwardAsyncConfig::class.java,
            ImageCleanupAsyncConfig::class.java,
            AuthObservationAsyncConfig::class.java,
            OauthAudienceAsyncConfig::class.java,
            ImageCompensationAsyncConfig::class.java,
            NotificationAsyncConfig::class.java
        )
        val EXECUTOR_NAMES = listOf(
            "titleAwardExecutor",
            ImageCleanupAsyncConfig.EXECUTOR_BEAN_NAME,
            AuthObservationAsyncConfig.EXECUTOR_BEAN_NAME,
            OauthAudienceAsyncConfig.EXECUTOR_BEAN_NAME,
            ImageCompensationAsyncConfig.EXECUTOR_BEAN_NAME,
            NotificationAsyncConfig.EXECUTOR_BEAN_NAME
        )
    }
}
