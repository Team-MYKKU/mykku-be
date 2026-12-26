package com.example.mykku.achievement.adapter.input.scheduler

import com.example.mykku.achievement.application.dto.RetryRecordedActivitiesCommand
import com.example.mykku.achievement.application.port.input.RetryRecordedActivitiesUseCase
import com.example.mykku.achievement.config.ActivityOutboxProperties
import com.example.mykku.config.ActivityOutboxSchedulingConfig
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.scheduling.config.TaskManagementConfigUtils
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList
import java.util.function.Supplier

@DisplayName("칭호 활동 재처리 주기 작업 배선 - 기본으로 켜지고 retry-enabled=false면 스케줄링과 주기 작업이 모두 없다 (BUG-05)")
class ActivityOutboxRetrySchedulerWiringTest {

    private val calls = CopyOnWriteArrayList<RetryRecordedActivitiesCommand>()

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(
            PropertiesConfig::class.java,
            ActivityOutboxSchedulingConfig::class.java,
            ActivityOutboxRetryScheduler::class.java
        )
        .withConfiguration(AutoConfigurations.of(TaskSchedulingAutoConfiguration::class.java))
        .withBean(Clock::class.java, Supplier { FIXED_CLOCK })
        .withBean(RetryRecordedActivitiesUseCase::class.java, Supplier { recordingUseCase() })

    @Test
    fun `설정이 없으면 주기 작업이 서고 지정한 간격마다 지금 시각에서 retry-min-age를 뺀 시각 기준으로 재처리를 부른다`() {
        contextRunner.withPropertyValues(INTERVAL, "achievement.activity-outbox.retry-min-age=30s").run { context ->
            assertThat(context).hasSingleBean(ActivityOutboxRetryScheduler::class.java)
            assertThat(context).hasBean(TaskManagementConfigUtils.SCHEDULED_ANNOTATION_PROCESSOR_BEAN_NAME)

            await().atMost(TIMEOUT).until { calls.size >= 2 }

            assertThat(calls.toSet()).containsExactly(RetryRecordedActivitiesCommand(NOW.minusSeconds(30)))
        }
    }

    @Test
    fun `retry-min-age가 없으면 1분 전에 기록된 행부터 고른다`() {
        contextRunner.withPropertyValues(INTERVAL).run {
            await().atMost(TIMEOUT).until { calls.isNotEmpty() }

            assertThat(calls.first()).isEqualTo(RetryRecordedActivitiesCommand(NOW.minusMinutes(1)))
        }
    }

    @Test
    fun `retry-enabled=false면 주기 작업도 스케줄링 후처리기도 만들지 않는다`() {
        contextRunner.withPropertyValues("achievement.activity-outbox.retry-enabled=false", INTERVAL).run { context ->
            assertThat(context).doesNotHaveBean(ActivityOutboxRetryScheduler::class.java)
            assertThat(context).doesNotHaveBean(TaskManagementConfigUtils.SCHEDULED_ANNOTATION_PROCESSOR_BEAN_NAME)
            assertThat(calls).isEmpty()
        }
    }

    @Test
    fun `주기와 첫 실행 지연은 같은 설정 키이고 기본값은 1분이다`() {
        val scheduled = ActivityOutboxRetryScheduler::class.java.getMethod("retry").getAnnotation(Scheduled::class.java)

        assertThat(listOf(scheduled.fixedDelayString, scheduled.initialDelayString))
            .containsOnly("\${achievement.activity-outbox.retry-interval:1m}")
    }

    private fun recordingUseCase(): RetryRecordedActivitiesUseCase = object : RetryRecordedActivitiesUseCase {
        override fun execute(command: RetryRecordedActivitiesCommand) {
            calls.add(command)
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(ActivityOutboxProperties::class)
    class PropertiesConfig

    private companion object {
        const val INTERVAL = "achievement.activity-outbox.retry-interval=50ms"
        val TIMEOUT: Duration = Duration.ofSeconds(10)
        val ZONE: ZoneId = ZoneId.of("Asia/Seoul")
        val FIXED_CLOCK: Clock = Clock.fixed(Instant.parse("2026-12-26T00:00:00Z"), ZONE)
        val NOW: LocalDateTime = LocalDateTime.now(FIXED_CLOCK)
    }
}
