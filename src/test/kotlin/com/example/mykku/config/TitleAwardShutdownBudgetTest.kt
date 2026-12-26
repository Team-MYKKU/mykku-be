package com.example.mykku.config

import ch.qos.logback.classic.Level
import com.example.mykku.achievement.config.ActivityOutboxProperties
import com.example.mykku.achievement.support.ProductionTitleAwardExecutor
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@DisplayName(
    "칭호 실행기 종료 드레인 예산 - 앱 종료 단계(timeout-per-shutdown-phase) + 종료 한 번의 드레인 대기 합(생명주기 정지·" +
        "빈 파괴) + 여유가 compose stop_grace_period·배포 스크립트 docker stop -t 안이다 (BUG-05, OPS-18, 교차 리뷰 #8)"
)
class TitleAwardShutdownBudgetTest {

    @Test
    fun `웹 종료 30초에 종료 한 번의 드레인 대기 합(기본 10초, dev 설정이 바꾸지 않음)과 여유 5초를 더해도 45초 안이다`() {
        val phase = seconds(onlyMatch(DEV_YML, PHASE))
        val composeGrace = seconds(onlyMatch(COMPOSE, GRACE))
        val scriptStop = Duration.ofSeconds(onlyMatch(DEPLOY_SCRIPT, STOP_TIMEOUT).toLong())
        val drainWaits = drainWaitsInOneShutdown()

        assertThat(listOf(phase, composeGrace, scriptStop))
            .containsExactly(Duration.ofSeconds(30), Duration.ofSeconds(45), Duration.ofSeconds(45))
        assertThat(drainWaits).isEqualTo(1)
        assertThat(ActivityOutboxProperties.DEFAULT_DRAIN_TIMEOUT).isEqualTo(Duration.ofSeconds(10))
        assertThat(Files.readString(DEV_YML, UTF_8)).doesNotContain(DRAIN_TIMEOUT_KEY)
        val drain = ActivityOutboxProperties.DEFAULT_DRAIN_TIMEOUT.multipliedBy(drainWaits.toLong())
        assertThat(phase.plus(drain).plus(MARGIN)).isLessThanOrEqualTo(scriptStop)
    }

    private fun drainWaitsInOneShutdown(): Int {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val production = ProductionTitleAwardExecutor.open(SHORT_DRAIN)
        try {
            production.executor.execute(ignoringInterrupts(started, release))
            check(started.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) { "칭호 실행기 스레드가 시작하지 않았습니다" }
            return LogCapture(TitleAwardAsyncConfig::class.java).use { logs ->
                production.close()
                logs.messages(Level.WARN).count { it == SPRING_AWAIT_TIMED_OUT }
            }
        } finally {
            release.countDown()
            production.close()
        }
    }

    private fun ignoringInterrupts(started: CountDownLatch, release: CountDownLatch) = Runnable {
        started.countDown()
        repeat(MAX_POLLS) { if (awaitQuietly(release)) return@Runnable }
    }

    private fun awaitQuietly(latch: CountDownLatch): Boolean =
        runCatching { latch.await(POLL_MILLIS, TimeUnit.MILLISECONDS) }.getOrDefault(false)

    private fun onlyMatch(file: Path, pattern: Regex): String =
        Files.readAllLines(file, UTF_8).mapNotNull { pattern.matchEntire(it)?.groupValues?.get(1) }.single()

    private fun seconds(value: String): Duration = Duration.ofSeconds(value.removeSuffix("s").toLong())

    private companion object {
        val DEV_YML: Path = Path.of("src/main/resources/application-dev.yml")
        val COMPOSE: Path = Path.of("docker-compose.dev.yml")
        val DEPLOY_SCRIPT: Path = Path.of("scripts/dev/replace-new-version.sh")
        val PHASE = Regex("^\\s+timeout-per-shutdown-phase:\\s*(\\d+s)\\s*$")
        val GRACE = Regex("^\\s+stop_grace_period:\\s*(\\d+s)\\s*$")
        val STOP_TIMEOUT = Regex("^STOP_TIMEOUT=(\\d+)\\s*$")
        val MARGIN: Duration = Duration.ofSeconds(5)
        val TIMEOUT: Duration = Duration.ofSeconds(30)
        const val DRAIN_TIMEOUT_KEY = "drain-timeout"
        const val SHORT_DRAIN = "achievement.activity-outbox.drain-timeout=300ms"
        const val SPRING_AWAIT_TIMED_OUT = "Timed out while waiting for executor 'titleAwardExecutor' to terminate"
        const val POLL_MILLIS = 10L
        const val MAX_POLLS = 3000
    }
}
