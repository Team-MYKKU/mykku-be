package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("어드민 로그인 화면 통합 테스트")
class AdminLoginViewTest : BaseControllerTest() {

    @Test
    @DisplayName("세션 없이 로그인 화면을 열면 200 HTML로 관리자 토큰 입력 폼을 그리고 오류 안내는 없다")
    fun `loginPage - 세션 없이 렌더링`() {
        getLoginPage("/admin/login")
            .statusCode(200)
            .contentType(containsString("text/html"))
            .body(containsString("<title>로그인 - MyKKU Admin</title>"))
            .body(containsString("<form method=\"post\" action=\"/admin/api/login\" id=\"loginForm\">"))
            .body(containsString("name=\"token\""))
            .body(not(containsString(ERROR_ALERT)))
    }

    @Test
    @DisplayName("error 파라미터가 있으면 세션 없이도 로그인 화면에 오류 안내를 그린다")
    fun `loginPage - error 파라미터면 오류 안내`() {
        getLoginPage("/admin/login?error")
            .statusCode(200)
            .contentType(containsString("text/html"))
            .body(containsString("action=\"/admin/api/login\""))
            .body(containsString(ERROR_ALERT))
    }

    private fun getLoginPage(path: String): ValidatableResponse {
        return RestAssured.given()
            .redirects().follow(false)
            .`when`()
            .get(path)
            .then()
    }

    companion object {
        private const val ERROR_ALERT = "class=\"alert alert-danger mt-3\" role=\"alert\""
    }
}
