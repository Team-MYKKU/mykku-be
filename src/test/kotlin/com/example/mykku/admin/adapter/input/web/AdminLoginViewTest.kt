package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpHeaders
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.mock.web.MockServletContext
import org.thymeleaf.TemplateEngine
import org.thymeleaf.context.WebContext
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext
import org.thymeleaf.web.servlet.JakartaServletWebApplication
import java.util.Locale

@DisplayName("어드민 로그인 화면 통합 테스트")
class AdminLoginViewTest : BaseControllerTest() {

    @Autowired
    private lateinit var templateEngine: TemplateEngine

    @Autowired
    private lateinit var applicationContext: ApplicationContext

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

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["/admin/login", "/admin/login?error"])
    @DisplayName(
        "로그인 화면 HTML은 지금 컨트롤러 모델 없이 login 템플릿만 그린 결과와 CSP nonce를 가리면 바이트가 같고, " +
            "nonce는 두 렌더링에서 서로 다르다 (MAINT-06, SEC-16)"
    )
    fun `loginPage - 지금 HTML은 모델 없이 그린 login 템플릿과 바이트가 같다`(path: String) {
        val response = RestAssured.given().redirects().follow(false).`when`().get(path)
        val served = String(response.asByteArray(), Charsets.UTF_8)
        val rendered = renderWithoutModel(path)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(HTML_UTF8)
        assertThat(AdminCspNonces.metaNonce(served)).isNotEqualTo(AdminCspNonces.metaNonce(rendered))
        assertThat(AdminCspNonces.mask(served))
            .startsWith("<!DOCTYPE html>")
            .isEqualTo(AdminCspNonces.mask(rendered))
    }

    private fun getLoginPage(path: String): ValidatableResponse {
        return RestAssured.given()
            .redirects().follow(false)
            .`when`()
            .get(path)
            .then()
    }

    private fun renderWithoutModel(path: String): String {
        val request = MockHttpServletRequest("GET", path.substringBefore('?'))
        path.substringAfter('?', "").takeIf { it.isNotEmpty() }?.let { request.addParameter(it, "") }
        val exchange = JakartaServletWebApplication.buildApplication(MockServletContext())
            .buildExchange(request, MockHttpServletResponse())
        val context = WebContext(exchange, Locale.getDefault())
        context.setVariable(EVALUATION_CONTEXT, ThymeleafEvaluationContext(applicationContext, null))
        return templateEngine.process(LOGIN_TEMPLATE, context)
    }

    companion object {
        private const val ERROR_ALERT = "class=\"alert alert-danger mt-3\" role=\"alert\""
        private const val HTML_UTF8 = "text/html;charset=UTF-8"
        private const val LOGIN_TEMPLATE = "admin/login"
        private const val EVALUATION_CONTEXT =
            ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME
    }
}
