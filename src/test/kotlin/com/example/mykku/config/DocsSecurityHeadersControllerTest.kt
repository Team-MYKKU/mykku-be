package com.example.mykku.config

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import io.restassured.config.RedirectConfig
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.boot.servlet.filter.OrderedFormContentFilter
import org.springframework.context.ApplicationContext

@DisplayName("API 문서 응답에만 nosniff·X-Frame-Options DENY를 붙인다 (SEC-18 부분)")
class DocsSecurityHeadersControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var registrations: ApplicationContext

    @Test
    fun `문서 HTML을 200으로 내줄 때 두 헤더를 한 번씩 붙인다`() {
        val response = get(PROBE_PAGE)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.contentType).startsWith("text/html")
        assertThat(response.asString()).contains("docs header probe")
        assertDocsHeaders(response)
    }

    @Test
    fun `docs 자체는 index로 302 리다이렉트하면서 두 헤더를 붙인다`() {
        val response = get("/docs")

        assertThat(response.statusCode).isEqualTo(302)
        assertThat(response.header("Location")).endsWith("/docs/index.html")
        assertDocsHeaders(response)
    }

    @ParameterizedTest
    @ValueSource(strings = ["/docs/no-such-page.html", "/docs/"])
    fun `문서 경로의 404 응답에도 두 헤더를 붙인다`(path: String) {
        val response = get(path)

        assertThat(response.statusCode).isEqualTo(404)
        assertDocsHeaders(response)
    }

    @Test
    fun `필터는 문서 경로에만 요청 본문을 읽는 필터보다 앞에 등록된다`() {
        val registration = registrations.getBean(
            DocsSecurityHeadersConfig.FILTER_NAME, FilterRegistrationBean::class.java
        )

        assertThat(registration.urlPatterns).containsExactly("/docs", "/docs/*")
        assertThat(registration.order).isLessThan(OrderedFormContentFilter.DEFAULT_ORDER)
    }

    @ParameterizedTest
    @ValueSource(strings = ["/api/v1/boards", "/actuator/health", "/admin/login", "/docsx", "/favicon.ico"])
    fun `문서가 아닌 경로에는 두 헤더가 없다`(path: String) {
        val response = get(path)

        assertThat(response.headers.hasHeaderWithName(CONTENT_TYPE_OPTIONS)).isFalse()
        assertThat(response.headers.hasHeaderWithName(FRAME_OPTIONS)).isFalse()
    }

    private fun assertDocsHeaders(response: Response) {
        assertThat(response.headers.getValues(CONTENT_TYPE_OPTIONS)).containsExactly("nosniff")
        assertThat(response.headers.getValues(FRAME_OPTIONS)).containsExactly("DENY")
    }

    private fun get(path: String): Response = RestAssured.given()
        .config(RestAssured.config().redirect(RedirectConfig.redirectConfig().followRedirects(false)))
        .`when`()
        .get(path)

    private companion object {
        const val CONTENT_TYPE_OPTIONS = "X-Content-Type-Options"
        const val FRAME_OPTIONS = "X-Frame-Options"
        const val PROBE_PAGE = "/docs/security-headers-probe.html"
    }
}
