package com.example.mykku.notification.adapter.output.event

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path

@DisplayName("compose 환경 변수 - 운영 compose가 커뮤니티 알림 두 변수를 기본 꺼짐·빈 허용 목록으로 앱에만 넘긴다 (명세 D18)")
class CommunityNotificationComposeTest {

    @Test
    fun `mykku-app environment에 두 변수가 기본값 false와 빈 값으로 있다`() {
        assertThat(serviceLines(APP_SERVICE).map(String::trim)).contains(ENABLED_LINE, ALLOWLIST_LINE)
    }

    @Test
    fun `두 변수는 compose 전체에서 한 번씩만 나온다`() {
        val mentions = Files.readAllLines(COMPOSE, UTF_8).filter { VARIABLE_PREFIX in it }.map(String::trim)

        assertThat(mentions).containsExactly(ENABLED_LINE, ALLOWLIST_LINE)
    }

    private fun serviceLines(service: String): List<String> {
        val lines = Files.readAllLines(COMPOSE, UTF_8)
        val start = lines.indexOf("  $service:")
        val end = (start + 1 until lines.size).firstOrNull { SERVICE_OR_TOP_LEVEL.matches(lines[it]) } ?: lines.size
        return lines.subList(start + 1, end)
    }

    private companion object {
        val COMPOSE: Path = Path.of("docker-compose.dev.yml")
        const val APP_SERVICE = "mykku-app"
        const val VARIABLE_PREFIX = "NOTIFICATION_COMMUNITY_"
        const val ENABLED_LINE = "- NOTIFICATION_COMMUNITY_ENABLED=\${NOTIFICATION_COMMUNITY_ENABLED:-false}"
        const val ALLOWLIST_LINE =
            "- NOTIFICATION_COMMUNITY_RECEIVERALLOWLIST=\${NOTIFICATION_COMMUNITY_RECEIVERALLOWLIST:-}"
        val SERVICE_OR_TOP_LEVEL = Regex("^( {2}[A-Za-z0-9_-]+:\\s*|\\S.*)$")
    }
}
