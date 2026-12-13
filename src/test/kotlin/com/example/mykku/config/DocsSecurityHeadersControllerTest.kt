package com.example.mykku.config

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import io.restassured.config.RedirectConfig
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("API 문서 응답에만 nosniff·X-Frame-Options DENY를 붙인다 (SEC-18 부분)")
class DocsSecurityHeadersControllerTest : BaseControllerTest() {

    @ParameterizedTest
    @ValueSource(strings = ["/docs", "/docs/", "/docs/index.html", "/docs/no-such-page.html"])
    fun `문서 경로는 상태와 상관없이 두 헤더를 한 번씩 받는다`(path: String) {
        val response = get(path)

        assertThat(response.headers.getValues(CONTENT_TYPE_OPTIONS)).containsExactly("nosniff")
        assertThat(response.headers.getValues(FRAME_OPTIONS)).containsExactly("DENY")
    }

    @ParameterizedTest
    @ValueSource(strings = ["/api/v1/boards", "/actuator/health", "/admin/login", "/docsx", "/favicon.ico"])
    fun `문서가 아닌 경로에는 두 헤더가 없다`(path: String) {
        val response = get(path)

        assertThat(response.headers.hasHeaderWithName(CONTENT_TYPE_OPTIONS)).isFalse()
        assertThat(response.headers.hasHeaderWithName(FRAME_OPTIONS)).isFalse()
    }

    private fun get(path: String): Response = RestAssured.given()
        .config(RestAssured.config().redirect(RedirectConfig.redirectConfig().followRedirects(false)))
        .`when`()
        .get(path)

    private companion object {
        const val CONTENT_TYPE_OPTIONS = "X-Content-Type-Options"
        const val FRAME_OPTIONS = "X-Frame-Options"
    }
}
