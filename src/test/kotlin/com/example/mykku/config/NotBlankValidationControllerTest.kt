package com.example.mykku.config

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.email.exception.EmailAuthErrorCode
import io.restassured.RestAssured
import io.restassured.response.Response
import jakarta.validation.Validator
import jakarta.validation.constraints.NotBlank
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType

@DisplayName("NotBlank 판정 통합 테스트 (Boot 3.5 판정 유지, bito 승인 U4-7)")
class NotBlankValidationControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var validator: Validator

    @ParameterizedTest
    @ValueSource(strings = ["\\u3000", "\\u2003"])
    fun `유니코드 공백만 있는 비밀번호는 blank가 아니어서 로그인 판정까지 가 401 EM201이다`(escapedPassword: String) {
        val response = login(escapedPassword)

        assertThat(response.statusCode).isEqualTo(401)
        assertThat(response.jsonPath().getString("code")).isEqualTo(EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD.code)
    }

    @ParameterizedTest
    @ValueSource(strings = ["\\u0000", "\\u001b", " ", ""])
    fun `제어 문자나 일반 공백만 있거나 빈 비밀번호는 blank라 400 C101이다`(escapedPassword: String) {
        val response = login(escapedPassword)

        assertThat(response.statusCode).isEqualTo(400)
        assertThat(response.jsonPath().getString("code")).isEqualTo(CommonErrorCode.INVALID_INPUT.code)
    }

    @ParameterizedTest
    @ValueSource(
        strings = ["", " ", "\t", "\n", "\r", "\u000B", "\u000C", "\u0000", "\u0001", "\u001B", "\u001F", " \u0000 "]
    )
    fun `앱 검증기는 U+0020 이하 문자로만 된 값을 blank로 본다`(value: String) {
        assertThat(validator.validate(NotBlankTarget(value))).hasSize(1)
    }

    @ParameterizedTest
    @ValueSource(strings = ["a", " a ", "\u00A0", "\u200B", "\u2003", "\u2028", "\u3000", "\uFEFF", "\u0085"])
    fun `앱 검증기는 U+0020보다 큰 문자가 있는 값을 blank로 보지 않는다`(value: String) {
        assertThat(validator.validate(NotBlankTarget(value))).isEmpty()
    }

    private fun login(escapedPassword: String): Response = RestAssured.given()
        .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
        .body("""{"email":"$EMAIL","password":"$escapedPassword"}""")
        .`when`()
        .post(LOGIN_PATH)

    data class NotBlankTarget(@field:NotBlank val value: String)

    private companion object {
        const val LOGIN_PATH = "/api/v1/email-auth/login"
        const val EMAIL = "nobody@example.com"
    }
}
