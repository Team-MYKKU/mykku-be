package com.example.mykku.auth.config

import com.sun.net.httpserver.Headers
import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference

@DisplayName("OAuth RestClient 요청 모양 단위 테스트")
class RestClientConfigTest {

    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)

    private val receivedHeaders = AtomicReference<Headers>()

    @BeforeEach
    fun startServer() {
        server.createContext(PATH) { exchange ->
            receivedHeaders.set(exchange.requestHeaders)
            val body = RESPONSE_BODY.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
    }

    @AfterEach
    fun stopServer() {
        server.stop(0)
    }

    @Test
    fun `외부 요청에 Accept-Encoding 헤더를 붙이지 않는다`() {
        RestClientConfig().restClient(OauthHttpClientProperties()).get().uri(url()).retrieve().toBodilessEntity()

        assertThat(receivedHeaders.get().containsKey("Accept-Encoding")).isFalse()
    }

    private fun url(): String = "http://${server.address.hostString}:${server.address.port}$PATH"

    private companion object {
        const val PATH = "/oauth-probe"
        const val RESPONSE_BODY = """{"id":4001}"""
    }
}
