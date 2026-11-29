package com.example.mykku.config

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Tomcat 요청 한도(Accept-Language 언어 수, 파라미터 수) 통합 테스트")
class TomcatRequestLimitControllerTest : BaseControllerTest() {

    @Test
    fun `Accept-Language 언어가 Tomcat 기본 한도 10개를 넘어 50개여도 정상 응답한다`() {
        val languages = (1..LANGUAGE_COUNT).joinToString(",") { "x$it;q=0.${it % 9 + 1}" }

        val response = RestAssured.given()
            .header("Accept-Language", languages)
            .`when`()
            .get(PATH)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.jsonPath().getString("message")).isEqualTo("success")
    }

    @Test
    fun `파라미터를 읽는 엔드포인트에 쿼리 파라미터가 1001개여도 정상 응답한다`() {
        val parameters = (1..PARAMETER_COUNT).associate { "p$it" to "v" } + ("keyword" to "abc")

        val response = RestAssured.given()
            .queryParams(parameters)
            .`when`()
            .get(SEARCH_PATH)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.jsonPath().getMap<String, Any>("data")).containsKey("boards")
    }

    private companion object {
        const val PATH = "/api/error-codes/domains"
        const val SEARCH_PATH = "/api/v1/search/feeds"
        const val LANGUAGE_COUNT = 50
        const val PARAMETER_COUNT = 1000
    }
}
