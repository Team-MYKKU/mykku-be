package com.example.mykku.config

import ch.qos.logback.classic.Level
import com.example.mykku.auth.config.OauthAudienceProperties
import com.example.mykku.common.logging.MdcTaskDecorator
import com.example.mykku.common.logging.RequestLogContext.REQUEST_ID_KEY
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.MDC
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.assertj.AssertableApplicationContext
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration
import org.springframework.core.task.TaskExecutor
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.util.ReflectionTestUtils
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@DisplayName("OAuth 발급 대상 관찰 실행기 배선 - 이름 빈·유한 큐·포화 시 버림·MDC 전파 (SEC-02)")
class OauthAudienceAsyncConfigTest {

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(PropertiesConfig::class.java, OauthAudienceAsyncConfig::class.java)
        .withConfiguration(AutoConfigurations.of(TaskExecutionAutoConfiguration::class.java))

    @Test
    fun `관찰 실행기는 코어·최대 스레드 2, 큐 100, oauth-audience- 스레드 이름, MdcTaskDecorator로 만든다`() {
        contextRunner.run { context ->
            val executor = observer(context)

            val sizes = listOf(executor.corePoolSize, executor.maxPoolSize, executor.queueCapacity)

            assertThat(sizes).containsExactly(2, 2, 100)
            assertThat(executor.threadNamePrefix).isEqualTo(OauthAudienceAsyncConfig.THREAD_NAME_PREFIX)
            assertThat(ReflectionTestUtils.getField(executor, "taskDecorator")).isSameAs(MdcTaskDecorator)
        }
    }

    @Test
    fun `관찰 실행기를 더해도 Boot 기본 실행기가 남고 한정자 없는 TaskExecutor 주입은 관찰 실행기가 아니다`() {
        contextRunner.run { context ->
            assertThat(context).hasBean("applicationTaskExecutor")
            assertThat(context.getBean(TaskExecutor::class.java)).isNotSameAs(observer(context))
        }
    }

    @Test
    fun `큐가 가득 차면 맡긴 쪽으로 예외를 던지지 않고 작업을 버리며 WARN을 남긴다`() {
        contextRunner
            .withPropertyValues("oauth.audience.observer-threads=1", "oauth.audience.observer-queue-capacity=1")
            .run { context -> assertDropsWhenSaturated(observer(context)) }
    }

    @Test
    fun `컨텍스트가 닫혀 실행기가 종료된 뒤 맡긴 작업은 예외 없이 버리고 큐 포화가 아닌 종료 문구로 남긴다`() {
        contextRunner.run { context ->
            val executor = observer(context)
            context.close()
            assertDropsAfterShutdown(executor)
        }
    }

    @Test
    fun `관찰 작업은 맡긴 요청 스레드의 MDC를 받는다`() {
        contextRunner.run { context ->
            val seen = CompletableFuture<String?>()
            MDC.put(REQUEST_ID_KEY, "req-observe-1")
            try {
                observer(context).execute { seen.complete(MDC.get(REQUEST_ID_KEY)) }
            } finally {
                MDC.clear()
            }
            assertThat(seen.get(5, TimeUnit.SECONDS)).isEqualTo("req-observe-1")
        }
    }

    private fun assertDropsWhenSaturated(executor: ThreadPoolTaskExecutor) {
        val release = CountDownLatch(1)
        val dropped = CountDownLatch(1)
        LogCapture(OauthAudienceAsyncConfig::class.java).use { capture ->
            executor.execute { release.await(5, TimeUnit.SECONDS) }
            executor.execute { release.await(5, TimeUnit.SECONDS) }
            assertThatCode { executor.execute { dropped.countDown() } }.doesNotThrowAnyException()
            release.countDown()
            assertThat(dropped.await(500, TimeUnit.MILLISECONDS)).isFalse()
            assertThat(capture.messages(Level.WARN).single()).contains("queueCapacity=1")
        }
    }

    private fun assertDropsAfterShutdown(executor: ThreadPoolTaskExecutor) {
        val ran = CountDownLatch(1)
        LogCapture(OauthAudienceAsyncConfig::class.java).use { capture ->
            assertThatCode { executor.execute { ran.countDown() } }.doesNotThrowAnyException()
            assertThat(capture.messages(Level.WARN)).isEmpty()
            assertThat(capture.messages(Level.INFO).single()).contains("종료 중")
        }
        assertThat(executor.threadPoolExecutor.isShutdown).isTrue()
        assertThat(ran.await(200, TimeUnit.MILLISECONDS)).isFalse()
    }

    private fun observer(context: AssertableApplicationContext): ThreadPoolTaskExecutor =
        context.getBean(OauthAudienceAsyncConfig.EXECUTOR_BEAN_NAME, ThreadPoolTaskExecutor::class.java)

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(OauthAudienceProperties::class)
    class PropertiesConfig
}
