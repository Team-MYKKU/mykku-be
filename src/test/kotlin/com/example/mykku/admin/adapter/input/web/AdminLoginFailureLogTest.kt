package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.controller.AdminViewController
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import org.apache.catalina.valves.RemoteIpValve
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.tomcat.TomcatWebServer
import org.springframework.boot.web.server.context.WebServerApplicationContext

@DisplayName("어드민 로그인 실패 로그의 접속 주소 - X-Forwarded-For를 오른쪽부터 읽어 내부 프록시 대역이 아닌 첫 주소 (OPS-15)")
class AdminLoginFailureLogTest : BaseControllerTest() {

    @Autowired
    private lateinit var webServerContext: WebServerApplicationContext

    @ParameterizedTest(name = "X-Forwarded-For [{0}] -> remoteAddr {1}")
    @CsvSource(
        "'198.51.100.1, 203.0.113.7', 203.0.113.7",
        "'198.51.100.1, 203.0.113.7, 10.0.0.5', 203.0.113.7",
        "203.0.113.9, 203.0.113.9",
        "'10.0.0.5', 10.0.0.5"
    )
    fun `X-Forwarded-For가 있으면 오른쪽부터 내부 프록시 대역이 아닌 첫 주소를 남긴다`(forwardedFor: String, expected: String) {
        assertThat(loginFailureWarnings(forwardedFor)).containsExactly("Admin login failed: remoteAddr=$expected")
    }

    @Test
    fun `X-Forwarded-For가 없으면 직접 연결한 루프백 주소를 남긴다`() {
        assertThat(loginFailureWarnings(null)).singleElement().isIn(LOOPBACK_WARNINGS)
    }

    @Test
    fun `실행 중인 Tomcat 엔진의 RemoteIpValve는 하나이고 X-Forwarded-For만 읽는다`() {
        val engine = (webServerContext.webServer as TomcatWebServer).tomcat.engine

        val valves = engine.pipeline.valves.filterIsInstance<RemoteIpValve>()

        assertThat(valves).hasSize(1)
        assertThat(valves.single().remoteIpHeader).isEqualTo("X-Forwarded-For")
        assertThat(listOf(valves.single().protocolHeader, valves.single().hostHeader)).containsOnlyNulls()
    }

    private fun loginFailureWarnings(forwardedFor: String?): List<String> {
        return LogCapture(AdminViewController::class.java).use { capture ->
            val request = RestAssured.given().formParam("token", "wrong-token").redirects().follow(false)
            forwardedFor?.let { request.header("X-Forwarded-For", it) }
            request.post("/admin/api/login").then().statusCode(302)
            capture.messages(Level.WARN)
        }
    }

    private companion object {
        val LOOPBACK_WARNINGS = listOf("127.0.0.1", "0:0:0:0:0:0:0:1").map { "Admin login failed: remoteAddr=$it" }
    }
}
