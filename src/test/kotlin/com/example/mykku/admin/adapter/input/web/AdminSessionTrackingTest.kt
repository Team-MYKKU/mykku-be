package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Value

@DisplayName("어드민 세션 추적 통합 테스트")
class AdminSessionTrackingTest : BaseControllerTest() {

    @Value("\${admin.token}")
    private lateinit var adminToken: String

    @Test
    @DisplayName("로그인 성공 - 현재 동작 - 302 Location에 세션 ID가 ;jsessionid로 붙고 같은 ID를 JSESSIONID 쿠키로도 준다")
    fun `login 성공 - 현재 동작 - Location에 jsessionid가 붙는다`() {
        val response = login(adminToken)

        assertThat(response.sessionId()).matches(SESSION_ID)
        assertThat(response.header("Location")).isEqualTo(url("/admin;jsessionid=${response.sessionId()}"))
    }

    @Test
    @DisplayName("로그인 실패 - 302 Location은 세션 ID가 붙지 않은 /admin/login?error이고 세션 쿠키를 주지 않는다")
    fun `login 실패 - Location에 jsessionid가 없고 세션을 만들지 않는다`() {
        val response = login("wrong-token")

        assertThat(response.header("Location")).isEqualTo(url("/admin/login?error"))
        assertThat(response.headers().hasHeaderWithName("Set-Cookie")).isFalse()
    }

    @Test
    @DisplayName("미인증 접근 - 302 Location은 세션 ID가 붙지 않은 /admin/login이다")
    fun `미인증 접근 - Location에 jsessionid가 없다`() {
        requestReport(null)
            .statusCode(302)
            .header("Location", equalTo(url("/admin/login")))
    }

    @Test
    @DisplayName("쿠키 세션 - 로그인 뒤 JSESSIONID 쿠키만으로 다음 요청이 인증되고 화면 링크에 ;jsessionid가 붙지 않는다")
    fun `쿠키 세션 - 다음 요청이 인증되고 링크에 jsessionid가 없다`() {
        val sessionId = login(adminToken).sessionId()

        requestReport(sessionId)
            .statusCode(200)
            .body(containsString("href=\"/admin/report?status=PENDING\""))
            .body(not(containsString(";jsessionid")))
    }

    @Test
    @DisplayName("URL 세션 ID - 현재 동작 - 쿠키 없이 경로의 ;jsessionid로 보낸 세션도 인증되고 화면 링크에 ;jsessionid가 붙는다")
    fun `URL 세션 ID - 현재 동작 - 경로의 세션 ID로 인증되고 링크에 붙는다`() {
        val sessionId = login(adminToken).sessionId()

        requestReportWithPathSessionId(sessionId)
            .statusCode(200)
            .body(containsString("href=\"/admin/report;jsessionid=$sessionId?status=PENDING\""))
    }

    @Test
    @DisplayName("로그아웃 - 302 Location은 세션 ID가 붙지 않은 /admin/login이고 그 세션 쿠키로는 다시 인증되지 않는다")
    fun `logout - Location에 jsessionid가 없고 세션이 끝난다`() {
        val sessionId = login(adminToken).sessionId()

        RestAssured.given()
            .sessionId(sessionId)
            .redirects().follow(false)
            .`when`()
            .post("/admin/logout")
            .then()
            .statusCode(302)
            .header("Location", equalTo(url("/admin/login")))
        requestReport(sessionId).statusCode(302).header("Location", equalTo(url("/admin/login")))
    }

    private fun login(token: String): ExtractableResponse<Response> {
        return RestAssured.given()
            .formParam("token", token)
            .redirects().follow(false)
            .`when`()
            .post("/admin/api/login")
            .then()
            .statusCode(302)
            .extract()
    }

    private fun requestReport(sessionId: String?): ValidatableResponse {
        val request = RestAssured.given().redirects().follow(false)
        sessionId?.let { request.sessionId(it) }
        return request.`when`().get("/admin/report").then()
    }

    private fun requestReportWithPathSessionId(sessionId: String): ValidatableResponse {
        return RestAssured.given()
            .urlEncodingEnabled(false)
            .redirects().follow(false)
            .`when`()
            .get("/admin/report;jsessionid=$sessionId")
            .then()
    }

    private fun url(path: String): String = "http://localhost:$port$path"

    private companion object {
        const val SESSION_ID = "[0-9A-F]{32}"
    }
}
