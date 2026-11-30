package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.contract.header.HeaderSummary
import io.restassured.RestAssured
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Value

@DisplayName("어드민 리다이렉트 고정 - X-Forwarded-* 헤더가 있어도 상태·Location 전체·헤더 목록·세션 쿠키 속성이 같다")
class AdminRedirectForwardedHeadersTest : BaseControllerTest() {

    @Value("\${admin.token}")
    private lateinit var adminToken: String

    @ParameterizedTest(name = "틀린 토큰 로그인 - {0}")
    @EnumSource(Forwarding::class)
    @DisplayName("틀린 토큰 로그인 - 302 Location은 http 절대 URL /admin/login?error이고 세션 쿠키가 없다")
    fun `틀린 토큰 로그인 - Location과 헤더 목록이 같다`(forwarding: Forwarding) {
        val response = login(forwarding, "wrong-token")

        assertThat(response.header(LOCATION)).isEqualTo(url("/admin/login?error"))
        assertThat(HeaderSummary.of(response, null)).isEqualTo(CONTROLLER_REDIRECT)
    }

    @ParameterizedTest(name = "맞는 토큰 로그인 - {0}")
    @EnumSource(Forwarding::class)
    @DisplayName("맞는 토큰 로그인 - 302 Location은 http 절대 URL /admin이고 세션 쿠키 속성은 Path·HttpOnly뿐이다")
    fun `맞는 토큰 로그인 - Location과 세션 쿠키 속성이 같다`(forwarding: Forwarding) {
        val response = login(forwarding, adminToken)

        assertThat(response.header(LOCATION)).isEqualTo(url("/admin"))
        assertThat(HeaderSummary.of(response, null)).isEqualTo(CONTROLLER_REDIRECT_WITH_SESSION)
    }

    @ParameterizedTest(name = "로그아웃 - {0}")
    @EnumSource(Forwarding::class)
    @DisplayName("로그아웃 - 302 Location은 http 절대 URL /admin/login이고 세션 쿠키가 없다")
    fun `로그아웃 - Location과 헤더 목록이 같다`(forwarding: Forwarding) {
        val sessionId = login(forwarding, adminToken).sessionId

        val response = request(forwarding).sessionId(sessionId).post("/admin/logout")

        assertThat(response.header(LOCATION)).isEqualTo(url("/admin/login"))
        assertThat(HeaderSummary.of(response, null)).isEqualTo(CONTROLLER_REDIRECT)
    }

    @ParameterizedTest(name = "미인증 GET /admin - {0}")
    @EnumSource(Forwarding::class)
    @DisplayName("미인증 GET /admin - 302 Location은 http 절대 URL /admin/login이고 세션 쿠키가 없다")
    fun `미인증 접근 - Location과 헤더 목록이 같다`(forwarding: Forwarding) {
        val response = request(forwarding).get("/admin")

        assertThat(response.header(LOCATION)).isEqualTo(url("/admin/login"))
        assertThat(HeaderSummary.of(response, null)).isEqualTo(INTERCEPTOR_REDIRECT)
    }

    private fun login(forwarding: Forwarding, token: String): Response {
        return request(forwarding).formParam("token", token).post("/admin/api/login")
    }

    private fun request(forwarding: Forwarding): RequestSpecification {
        return RestAssured.given().headers(forwarding.headers).redirects().follow(false)
    }

    private fun url(path: String): String = "http://localhost:$port$path"

    enum class Forwarding(val headers: Map<String, String>) {
        NONE(emptyMap()),
        PROXY(
            mapOf(
                "X-Forwarded-For" to "198.51.100.1, 203.0.113.7",
                "X-Forwarded-Proto" to "https",
                "X-Forwarded-Port" to "443"
            )
        )
    }

    private companion object {
        const val LOCATION = "Location"
        const val GENERATED_REQUEST_ID = "X-Request-ID 생성값(^[0-9a-f]{8}$)"
        const val CONTROLLER_REDIRECT =
            "HTTP 302 | 헤더 [Content-Language, Location, X-Request-ID] | Content-Type 없음 | $GENERATED_REQUEST_ID"
        const val CONTROLLER_REDIRECT_WITH_SESSION =
            "HTTP 302 | 헤더 [Content-Language, Location, Set-Cookie, X-Request-ID] | Content-Type 없음 | " +
                "$GENERATED_REQUEST_ID | Set-Cookie JSESSIONID=<SESSION:32HEX>; Path=/; HttpOnly"
        const val INTERCEPTOR_REDIRECT =
            "HTTP 302 | 헤더 [Location, X-Request-ID] | Content-Type 없음 | $GENERATED_REQUEST_ID"
    }
}
