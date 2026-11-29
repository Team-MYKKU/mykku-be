package com.example.mykku.common.exception

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("비밀번호 검증 실패 응답 고정 - 검증 로그를 바꿔도 400 C101 응답 바이트가 같다 (SEC-03)")
class PasswordValidationResponseTest : BaseControllerTest() {

    @Test
    fun `회원가입 - 비밀번호가 Pattern만 어기면 Pattern 메시지 하나로 응답한다`() {
        val response = json().body("""{"email":"a@b.com","password":"my.pass.word1"}""").post(SIGNUP)

        assertInvalidInput(response, bodyOf(EMAIL_AUTH_PATTERN))
    }

    @Test
    fun `비밀번호 재설정 - 새 비밀번호가 Pattern만 어기면 Pattern 메시지 하나로 응답한다`() {
        val response = json().body("""{"email":"a@b.com","code":"123456","newPassword":"abcdefgh1"}""").post(RESET)

        assertInvalidInput(response, bodyOf(EMAIL_AUTH_PATTERN))
    }

    @Test
    fun `비밀번호 변경 - 새 비밀번호가 Pattern만 어기면 Pattern 메시지 하나로 응답한다`() {
        val member = createAndSaveMember()

        val response = json().header(AUTHORIZATION, getBearerToken(member.id))
            .body("""{"currentPassword":"oldPassword123!","newPassword":"abc"}""")
            .put(CHANGE_PASSWORD)

        assertInvalidInput(response, bodyOf(MEMBER_PATTERN))
    }

    @Test
    fun `회원가입 - 비밀번호가 Size와 Pattern을 함께 어기면 두 메시지를 어느 순서로든 쉼표로 이은 본문이다`() {
        val response = json().body("""{"email":"a@b.com","password":"abc"}""").post(SIGNUP)

        assertInvalidInput(response, *sizeAndPatternBodies())
    }

    @Test
    fun `비밀번호 재설정 - 새 비밀번호가 Size와 Pattern을 함께 어기면 두 메시지를 어느 순서로든 쉼표로 이은 본문이다`() {
        val response = json().body("""{"email":"a@b.com","code":"123456","newPassword":"abc"}""").post(RESET)

        assertInvalidInput(response, *sizeAndPatternBodies())
    }

    @Test
    fun `회원가입 - 비밀번호 값이 따옴표 없는 깨진 JSON이면 고정 메시지로 응답한다`() {
        val response = json().body("""{"email":"a@b.com","password":Secret1234}""").post(SIGNUP)

        assertInvalidInput(response, bodyOf(CommonErrorCode.INVALID_INPUT.message))
    }

    private fun json(): RequestSpecification = RestAssured.given().contentType(ContentType.JSON)

    private fun assertInvalidInput(response: Response, vararg expectedBodies: String) {
        assertThat(response.statusCode).isEqualTo(400)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8)).isIn(*expectedBodies)
    }

    private fun sizeAndPatternBodies(): Array<String> = arrayOf(
        bodyOf("$EMAIL_AUTH_SIZE, $EMAIL_AUTH_PATTERN"),
        bodyOf("$EMAIL_AUTH_PATTERN, $EMAIL_AUTH_SIZE")
    )

    private fun bodyOf(message: String): String =
        """{"code":"${CommonErrorCode.INVALID_INPUT.code}","message":"$message"}"""

    private companion object {
        const val SIGNUP = "/api/v1/email-auth/signup"
        const val RESET = "/api/v1/email-auth/reset-password"
        const val CHANGE_PASSWORD = "/api/v1/members/password"
        const val AUTHORIZATION = "Authorization"
        const val EMAIL_AUTH_SIZE = "비밀번호는 최소 8자 이상이어야 합니다"
        const val EMAIL_AUTH_PATTERN = "비밀번호는 영문, 숫자, 특수문자를 모두 포함해야 합니다"
        const val MEMBER_PATTERN = "비밀번호는 8자 이상, 영문, 숫자, 특수문자를 포함해야 합니다"
    }
}
