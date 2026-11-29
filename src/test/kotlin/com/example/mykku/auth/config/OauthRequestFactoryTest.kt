package com.example.mykku.auth.config

import com.example.mykku.util.FullBacklogListener
import com.example.mykku.util.LocalHttpServer
import com.example.mykku.util.StallingTcpServer
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.web.client.ResourceAccessException
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import java.io.IOException
import java.net.http.HttpClient
import java.net.http.HttpConnectTimeoutException
import java.net.http.HttpTimeoutException
import java.time.Duration
import java.util.concurrent.TimeUnit

@Timeout(value = 30, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
@DisplayName("OAuth 요청 팩토리 생성 함수의 연결·읽기 타임아웃 (127.0.0.1 대역)")
class OauthRequestFactoryTest {

    @Test
    fun `연결이 맺어지지 않으면 연결 타임아웃 뒤 HttpConnectTimeoutException으로 끝난다`() {
        FullBacklogListener().use { listener ->
            val failure = timedFailure(factory(connect = SHORT, read = LONG), listener.port)

            assertThat(failure.exception).isExactlyInstanceOf(ResourceAccessException::class.java)
            assertThat(failure.exception.cause).isExactlyInstanceOf(HttpConnectTimeoutException::class.java)
            assertThat(failure.elapsed).isBetween(SHORT, LONG)
        }
    }

    @Test
    fun `연결 뒤 응답 헤더가 오지 않으면 읽기 타임아웃 뒤 HttpTimeoutException으로 끝난다`() {
        StallingTcpServer().use { server ->
            val failure = timedFailure(factory(connect = LONG, read = SHORT), server.port)

            assertThat(failure.exception).isExactlyInstanceOf(ResourceAccessException::class.java)
            assertThat(failure.exception.cause).isExactlyInstanceOf(HttpTimeoutException::class.java)
            assertThat(failure.elapsed).isBetween(SHORT, LONG)
            await().atMost(LONG).untilAsserted { assertThat(server.acceptedConnections).isEqualTo(1) }
        }
    }

    @Test
    fun `응답 헤더 뒤 본문이 멈춰도 읽기 타임아웃이 요청 전체 상한이라 그 안에 끝난다`() {
        StallingTcpServer(STALLED_BODY_HEAD).use { server ->
            val failure = timedFailure(factory(connect = LONG, read = MEDIUM), server.port)

            assertThat(failure.exception.cause).isExactlyInstanceOf(IOException::class.java).hasMessage("closed")
            assertThat(failure.elapsed).isBetween(MEDIUM, LONG)
        }
    }

    @Test
    fun `타임아웃보다 빨리 온 응답은 그대로 읽는다`() {
        LocalHttpServer().use { server ->
            server.reply("/ok", LocalHttpServer.Reply(200, """{"ok":true}"""))

            val body = RestClient.builder().requestFactory(factory(MEDIUM, MEDIUM)).build()
                .get().uri(server.url("/ok")).retrieve().body(String::class.java)

            assertThat(body).isEqualTo("""{"ok":true}""")
        }
    }

    @Test
    fun `생성 함수는 HttpClient 기본값에 연결 타임아웃만 더하고 읽기 타임아웃을 요청 팩토리에 둔다`() {
        val factory = factory(connect = SHORT, read = LONG)
        val httpClient = ReflectionTestUtils.getField(factory, "httpClient") as HttpClient

        assertThat(httpClient.connectTimeout()).contains(SHORT)
        assertThat(httpClient.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER)
        assertThat(httpClient.version()).isEqualTo(HttpClient.Version.HTTP_2)
        assertThat(ReflectionTestUtils.getField(factory, "readTimeout")).isEqualTo(LONG)
    }

    private fun factory(connect: Duration, read: Duration): JdkClientHttpRequestFactory =
        RestClientConfig.oauthRequestFactory(connect, read)

    private fun timedFailure(factory: JdkClientHttpRequestFactory, port: Int): TimedFailure {
        val client = RestClient.builder().requestFactory(factory).build()
        val started = System.nanoTime()
        val exception = assertThrows<RestClientException> {
            client.get().uri("http://127.0.0.1:$port/oauth2/v2/userinfo").retrieve().body(String::class.java)
        }
        return TimedFailure(exception, Duration.ofNanos(System.nanoTime() - started))
    }

    private data class TimedFailure(val exception: RestClientException, val elapsed: Duration)

    private companion object {
        val SHORT: Duration = Duration.ofMillis(300)
        val MEDIUM: Duration = Duration.ofSeconds(2)
        val LONG: Duration = Duration.ofSeconds(10)
        const val STALLED_BODY_HEAD =
            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 100\r\n\r\n{\"id\":"
    }
}
