package com.example.mykku.config

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.HttpHeaders

@DisplayName("요청 경로 끝 확장자에 따른 Content-Disposition 통합 테스트")
class WebConfigContentDispositionControllerTest : BaseControllerTest() {

    @ParameterizedTest
    @ValueSource(strings = ["sample.yaml", "sample.json", "sample.xml", "sample.yml"])
    fun `안전한 확장자로 끝나는 경로의 200 응답에는 Content-Disposition을 붙이지 않는다`(segment: String) {
        val response = errorCodesOf(segment)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.header(HttpHeaders.CONTENT_DISPOSITION)).isNull()
    }

    @ParameterizedTest
    @ValueSource(strings = ["sample.exe", "sample.bat"])
    fun `안전하지 않은 확장자로 끝나는 경로의 200 응답에는 inline filename f txt를 붙인다`(segment: String) {
        val response = errorCodesOf(segment)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.header(HttpHeaders.CONTENT_DISPOSITION)).isEqualTo("inline;filename=f.txt")
    }

    private fun errorCodesOf(segment: String): Response = RestAssured.given()
        .`when`()
        .get("/api/error-codes/$segment")
}
