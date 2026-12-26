package com.example.mykku.config

import com.example.mykku.achievement.config.ActivityOutboxProperties
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration

@DisplayName(
    "칭호 실행기 종료 드레인 예산 - 앱 종료 단계(timeout-per-shutdown-phase) + 드레인 기본값 + 여유가 " +
        "compose stop_grace_period·배포 스크립트 docker stop -t 안이다 (BUG-05, OPS-18)"
)
class TitleAwardShutdownBudgetTest {

    @Test
    fun `웹 종료 단계 30초와 드레인 기본 10초(dev 설정이 바꾸지 않음)에 여유 5초를 더해도 docker stop 유예 45초 안에 끝난다`() {
        val phase = seconds(onlyMatch(DEV_YML, PHASE))
        val composeGrace = seconds(onlyMatch(COMPOSE, GRACE))
        val scriptStop = Duration.ofSeconds(onlyMatch(DEPLOY_SCRIPT, STOP_TIMEOUT).toLong())

        assertThat(listOf(phase, composeGrace, scriptStop))
            .containsExactly(Duration.ofSeconds(30), Duration.ofSeconds(45), Duration.ofSeconds(45))
        assertThat(ActivityOutboxProperties.DEFAULT_DRAIN_TIMEOUT).isEqualTo(Duration.ofSeconds(10))
        assertThat(Files.readString(DEV_YML, UTF_8)).doesNotContain(DRAIN_TIMEOUT_KEY)
        val worstCase = phase.plus(ActivityOutboxProperties.DEFAULT_DRAIN_TIMEOUT).plus(MARGIN)
        assertThat(worstCase).isLessThanOrEqualTo(scriptStop)
    }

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
        const val DRAIN_TIMEOUT_KEY = "drain-timeout"
    }
}
