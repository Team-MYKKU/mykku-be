package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.controller.AdminViewController
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contract.header.HeaderSummary
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Value

@DisplayName("어드민 로그인 현재 동작 고정 - 빈 토큰·공백 토큰·토큰 누락·틀린 토큰·맞는 토큰의 상태·Location·헤더·세션 쿠키·로그")
class AdminLoginCurrentBehaviorTest : BaseControllerTest() {

    @Value("\${admin.token}")
    private lateinit var adminToken: String

    @ParameterizedTest(name = "token=[{0}]")
    @ValueSource(strings = ["", " ", "   ", "\t", "wrong-token"])
    @DisplayName("빈 값·공백·틀린 토큰은 302 /admin/login?error이고 세션 쿠키가 없으며 실패 WARN 한 줄을 남긴다")
    fun `틀리거나 빈 토큰은 실패 302`(token: String) {
        LogCapture(AdminViewController::class.java).use { capture ->
            val response = login(token)

            assertThat(response.header(LOCATION)).isEqualTo(url("/admin/login?error"))
            assertThat(HeaderSummary.of(response, null)).isEqualTo(FAILURE_REDIRECT)
            assertThat(capture.messages(Level.WARN)).singleElement().asString().startsWith(FAILURE_LOG)
        }
    }

    @Test
    @DisplayName("맞는 토큰은 302 /admin이고 새 세션 쿠키를 준다")
    fun `맞는 토큰은 성공 302`() {
        val response = login(adminToken)

        assertThat(response.header(LOCATION)).isEqualTo(url("/admin"))
        assertThat(HeaderSummary.of(response, null)).isEqualTo(SUCCESS_REDIRECT)
    }

    @Test
    @DisplayName("token 파라미터가 없으면 컨트롤러에 닿기 전에 400 C105 JSON이고 세션 쿠키가 없다")
    fun `토큰 누락은 400 C105`() {
        val response = RestAssured.given().redirects().follow(false).post(LOGIN)

        assertThat(response.statusCode).isEqualTo(400)
        assertThat(response.asString()).isEqualTo(missingTokenBody())
        assertThat(response.headers().hasHeaderWithName("Set-Cookie")).isFalse()
    }

    private fun login(token: String): Response =
        RestAssured.given().formParam("token", token).redirects().follow(false).post(LOGIN)

    private fun missingTokenBody(): String {
        val code = CommonErrorCode.MISSING_REQUEST_PARAMETER
        return """{"code":"${code.code}","message":"${code.message}"}"""
    }

    private fun url(path: String): String = "http://localhost:$port$path"

    private companion object {
        const val LOGIN = "/admin/api/login"
        const val LOCATION = "Location"
        const val FAILURE_LOG = "Admin login failed: remoteAddr="
        const val GENERATED_REQUEST_ID = "X-Request-ID 생성값(^[0-9a-f]{8}$)"
        const val FAILURE_REDIRECT =
            "HTTP 302 | 헤더 [Content-Language, Location, X-Request-ID] | Content-Type 없음 | $GENERATED_REQUEST_ID"
        const val SUCCESS_REDIRECT =
            "HTTP 302 | 헤더 [Content-Language, Location, Set-Cookie, X-Request-ID] | Content-Type 없음 | " +
                "$GENERATED_REQUEST_ID | Set-Cookie JSESSIONID=<SESSION:32HEX>; Path=/; HttpOnly"
    }
}
