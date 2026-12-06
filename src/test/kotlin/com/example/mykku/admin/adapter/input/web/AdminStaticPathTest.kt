package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.config.InterceptorChains
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping

@DisplayName("어드민 정적 경로 현재 동작 고정 - /admin/static/** 세션 검사 제외와 컨트롤러 매핑 없음 (MAINT-06)")
class AdminStaticPathTest : BaseControllerTest() {

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private lateinit var handlerMapping: RequestMappingHandlerMapping

    @Test
    @DisplayName("세션 없이 GET /admin/static/x를 부르면 지금은 세션 검사 없이 404 C201이고, 정적 경로 밖의 없는 어드민 화면 경로는 로그인으로 302다")
    fun `지금 미인증 정적 경로 요청은 404 C201이다`() {
        val response = anonymousGet(STATIC_PATH)

        val errorCode = CommonErrorCode.ENDPOINT_NOT_FOUND
        assertThat(response.statusCode).isEqualTo(HttpStatus.NOT_FOUND.value())
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), Charsets.UTF_8))
            .isEqualTo("""{"code":"${errorCode.code}","message":"${errorCode.message}"}""")
        assertThat(anonymousGet(NON_STATIC_PATH).statusCode).isEqualTo(HttpStatus.FOUND.value())
    }

    @Test
    @DisplayName("RequestMappingHandlerMapping에는 지금 /admin/static으로 시작하는 컨트롤러 매핑이 없고 GET /admin/static/x를 받는 핸들러도 없다")
    fun `지금 정적 경로 아래 컨트롤러 매핑은 0건이다`() {
        val patterns = handlerMapping.handlerMethods.keys.flatMap { it.patternValues }

        assertThat(patterns).anyMatch { it.startsWith(ADMIN_PREFIX) }
        assertThat(patterns.filter { it.startsWith(STATIC_PREFIX) }).isEmpty()
        assertThat(handlerMapping.getHandler(InterceptorChains.request("GET", STATIC_PATH))).isNull()
    }

    private fun anonymousGet(path: String): Response {
        return RestAssured.given().redirects().follow(false).`when`().get(path)
    }

    private companion object {
        const val ADMIN_PREFIX = "/admin/"
        const val STATIC_PREFIX = "/admin/static"
        const val STATIC_PATH = "/admin/static/x"
        const val NON_STATIC_PATH = "/admin/x"
    }
}
