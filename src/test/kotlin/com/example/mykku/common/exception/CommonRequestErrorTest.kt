package com.example.mykku.common.exception

import com.example.mykku.BaseControllerTest
import com.example.mykku.email.dto.EmailLoginRequest
import io.restassured.RestAssured
import io.restassured.http.ContentType
import jakarta.validation.Validator
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("공통 요청 에러 테스트 (C204, C103, C101 다중 검증 실패)")
class CommonRequestErrorTest : BaseControllerTest() {

    @Autowired
    private lateinit var validator: Validator

    @Test
    @DisplayName("produces를 선언하지 않은 JSON API(GET /api/error-codes)에 Accept: application/xml을 보내면 406 C204를 JSON으로 돌려준다")
    fun `JSON만 쓰는 API에 XML을 요구하면 406 C204`() {
        RestAssured.given()
            .accept("application/xml")
            .`when`()
            .get("/api/error-codes")
            .then()
            .statusCode(406)
            .contentType(ContentType.JSON)
            .body("code", equalTo(CommonErrorCode.NOT_ACCEPTABLE.code))
    }

    @Test
    @DisplayName("PageableValidator를 쓰는 목록 API(GET /api/v1/fan-notes)에 page=-1을 보내면 400 C103")
    fun `page가 음수면 400 C103`() {
        RestAssured.given()
            .queryParam("page", -1)
            .`when`()
            .get("/api/v1/fan-notes")
            .then()
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_PAGE_NUMBER.code))
    }

    @Test
    @DisplayName(
        "두 필드가 검증에 실패하면 400 C101이고 message는 Validator가 같은 요청 DTO에 내는 검증 메시지 두 개를 \", \"로 " +
            "이어 붙인 것이다 (이어 붙이는 순서는 정해져 있지 않아 집합으로 비교)"
    )
    fun `두 필드 검증 실패 메시지는 쉼표로 이어 붙인다`() {
        val request = EmailLoginRequest(email = "not-an-email", password = "")
        val expected = validator.validate(request).map { it.message }

        val message = RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/email-auth/login")
            .then()
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
            .extract().path<String>("message")

        assertThat(expected).hasSize(2)
        assertThat(message.split(", ")).containsExactlyInAnyOrderElementsOf(expected)
    }
}
