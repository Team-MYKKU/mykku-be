package com.example.mykku.auth.config

import com.example.mykku.auth.support.OauthLoginTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.test.util.ReflectionTestUtils
import java.net.http.HttpClient
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration

@DisplayName("OAuth RestClient 타임아웃 값 (D16 (나): nginx proxy_read_timeout보다 길게 65초)")
class OauthRestClientTimeoutConfigTest : OauthLoginTestSupport() {

    @Test
    fun `빈의 HttpClient 연결 타임아웃과 요청 팩토리 읽기 타임아웃은 65초다`() {
        val factory = beanRequestFactory()
        val httpClient = ReflectionTestUtils.getField(factory, "httpClient") as HttpClient

        assertThat(httpClient.connectTimeout()).contains(SIXTY_FIVE_SECONDS)
        assertThat(ReflectionTestUtils.getField(factory, "readTimeout")).isEqualTo(SIXTY_FIVE_SECONDS)
    }

    @Test
    fun `타임아웃은 설정 키 없는 상수 65초다`() {
        assertThat(RestClientConfig.OAUTH_CONNECT_TIMEOUT).isEqualTo(SIXTY_FIVE_SECONDS)
        assertThat(RestClientConfig.OAUTH_READ_TIMEOUT).isEqualTo(SIXTY_FIVE_SECONDS)
    }

    @Test
    fun `타임아웃은 nginx proxy_read_timeout보다 길어 무응답 때 앱은 지금처럼 nginx 504를 받는다`() {
        val nginxReadTimeout = nginxReadTimeout()

        assertThat(nginxReadTimeout).isEqualTo(Duration.ofSeconds(60))
        assertThat(RestClientConfig.OAUTH_CONNECT_TIMEOUT).isGreaterThan(nginxReadTimeout)
        assertThat(RestClientConfig.OAUTH_READ_TIMEOUT).isGreaterThan(nginxReadTimeout)
    }

    private fun nginxReadTimeout(): Duration {
        val match = checkNotNull(NGINX_READ_TIMEOUT.find(Files.readString(NGINX_CONFIG))) {
            "$NGINX_CONFIG 에서 proxy_read_timeout을 찾지 못했습니다"
        }
        return Duration.ofSeconds(match.groupValues[1].toLong())
    }

    private companion object {
        val SIXTY_FIVE_SECONDS: Duration = Duration.ofSeconds(65)
        val NGINX_CONFIG: Path = Path.of("nginx/vhost.d/default")
        val NGINX_READ_TIMEOUT = Regex("""(?m)^\s*proxy_read_timeout\s+(\d+)s?\s*;""")
    }
}
