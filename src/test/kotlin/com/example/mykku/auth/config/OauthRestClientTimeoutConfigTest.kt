package com.example.mykku.auth.config

import com.example.mykku.auth.support.OauthLoginTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.context.properties.bind.BindException
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource
import org.springframework.test.util.ReflectionTestUtils
import java.net.http.HttpClient
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration

@DisplayName("OAuth RestClient 타임아웃 값 (D16 (나): nginx proxy_read_timeout보다 길게 65초)")
class OauthRestClientTimeoutConfigTest : OauthLoginTestSupport() {

    @Autowired
    private lateinit var properties: OauthHttpClientProperties

    @Test
    fun `빈의 HttpClient 연결 타임아웃과 요청 팩토리 읽기 타임아웃은 65초다`() {
        val factory = beanRequestFactory()
        val httpClient = ReflectionTestUtils.getField(factory, "httpClient") as HttpClient

        assertThat(httpClient.connectTimeout()).contains(SIXTY_FIVE_SECONDS)
        assertThat(ReflectionTestUtils.getField(factory, "readTimeout")).isEqualTo(SIXTY_FIVE_SECONDS)
    }

    @Test
    fun `설정을 주지 않으면 연결·읽기 타임아웃 기본값은 65초다`() {
        assertThat(properties).isEqualTo(OauthHttpClientProperties(SIXTY_FIVE_SECONDS, SIXTY_FIVE_SECONDS))
        assertThat(OauthHttpClientProperties()).isEqualTo(properties)
    }

    @Test
    fun `기본 타임아웃은 nginx proxy_read_timeout보다 길어 무응답 때 앱은 지금처럼 nginx 504를 받는다`() {
        val nginxReadTimeout = nginxReadTimeout()

        assertThat(nginxReadTimeout).isEqualTo(Duration.ofSeconds(60))
        assertThat(OauthHttpClientProperties.DEFAULT_TIMEOUT).isGreaterThan(nginxReadTimeout)
    }

    @Test
    fun `0이나 음수 타임아웃은 기동할 때 거부한다`() {
        assertThrows<IllegalArgumentException> { OauthHttpClientProperties(connectTimeout = Duration.ZERO) }
        assertThrows<IllegalArgumentException> { OauthHttpClientProperties(readTimeout = Duration.ofSeconds(-1)) }
    }

    @Test
    fun `nginx proxy_read_timeout 이하 타임아웃은 기동할 때 거부하고 그보다 길면 받는다`() {
        assertThat(OauthHttpClientProperties.PROXY_READ_TIMEOUT).isEqualTo(nginxReadTimeout())
        assertThrows<IllegalArgumentException> { OauthHttpClientProperties(connectTimeout = Duration.ofSeconds(60)) }
        assertThrows<IllegalArgumentException> { OauthHttpClientProperties(readTimeout = Duration.ofSeconds(30)) }

        val justAbove = OauthHttpClientProperties(Duration.ofSeconds(61), Duration.ofSeconds(61))

        assertThat(justAbove.connectTimeout).isEqualTo(Duration.ofSeconds(61))
        assertThat(justAbove.readTimeout).isEqualTo(Duration.ofSeconds(61))
    }

    @Test
    fun `설정값의 단위 없는 숫자는 초로 읽고 단위를 붙이면 그 단위로 읽는다`() {
        val bound = bind("oauth.http-client.connect-timeout" to "70", "oauth.http-client.read-timeout" to "65000ms")

        assertThat(bound).isEqualTo(OauthHttpClientProperties(Duration.ofSeconds(70), Duration.ofSeconds(65)))
    }

    @Test
    fun `설정값이 nginx proxy_read_timeout 이하이면 바인딩이 실패해 기동하지 않는다`() {
        val failure = assertThrows<BindException> { bind("oauth.http-client.read-timeout" to "30s") }

        assertThat(failure).hasRootCauseInstanceOf(IllegalArgumentException::class.java)
    }

    private fun bind(vararg values: Pair<String, String>): OauthHttpClientProperties =
        Binder(MapConfigurationPropertySource(values.toMap()))
            .bind(PREFIX, OauthHttpClientProperties::class.java)
            .get()

    private fun nginxReadTimeout(): Duration {
        val match = checkNotNull(NGINX_READ_TIMEOUT.find(Files.readString(NGINX_CONFIG))) {
            "$NGINX_CONFIG 에서 proxy_read_timeout을 찾지 못했습니다"
        }
        return Duration.ofSeconds(match.groupValues[1].toLong())
    }

    private companion object {
        const val PREFIX = "oauth.http-client"
        val SIXTY_FIVE_SECONDS: Duration = Duration.ofSeconds(65)
        val NGINX_CONFIG: Path = Path.of("nginx/vhost.d/default")
        val NGINX_READ_TIMEOUT = Regex("""(?m)^\s*proxy_read_timeout\s+(\d+)s?\s*;""")
    }
}
