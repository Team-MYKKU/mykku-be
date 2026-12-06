package com.example.mykku.common.exception

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.path.json.JsonPath
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("현재 동작 - 비밀번호 규칙 위반 400 C101: 위반이 하나면 message 바이트가 그 문구 하나, 여럿이면 문구들을 어떤 순서로든 쉼표로 이은 것 (MAINT-30)")
class PasswordRuleViolationResponseTest : BaseControllerTest() {

    @ParameterizedTest(name = "{0}")
    @MethodSource("singleViolations")
    fun `현재 동작 - 비밀번호 규칙 하나만 어기면 400 C101이고 message는 그 규칙의 문구 하나뿐이다`(case: ViolationCase) {
        val response = send(case)

        assertThat(response.statusCode).isEqualTo(400)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8))
            .isEqualTo("""{"code":"${CommonErrorCode.INVALID_INPUT.code}","message":"${case.messages.single()}"}""")
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("multipleViolations")
    fun `현재 동작 - 여러 규칙을 함께 어기면 400 C101이고 message는 위반 문구들을 어떤 순서로든 쉼표로 이은 것이다`(case: ViolationCase) {
        val response = send(case)

        assertThat(response.statusCode).isEqualTo(400)
        val body = JsonPath(String(response.asByteArray(), UTF_8))
        assertThat(body.getString("code")).isEqualTo(CommonErrorCode.INVALID_INPUT.code)
        assertThat(body.getString("message")).isIn(orderings(case.messages).map { it.joinToString(", ") })
    }

    private fun orderings(messages: List<String>): List<List<String>> {
        if (messages.size <= 1) return listOf(messages)
        return messages.flatMap { first -> orderings(messages - first).map { listOf(first) + it } }
    }

    private fun send(case: ViolationCase): Response {
        val spec = RestAssured.given().contentType(ContentType.JSON).body(case.endpoint.body(case.password, case.other))
        if (case.endpoint != Endpoint.CHANGE) {
            return spec.post(case.endpoint.path)
        }
        return spec.header("Authorization", getBearerToken(createAndSaveMember().id)).put(case.endpoint.path)
    }

    enum class Endpoint(val path: String) {
        SIGNUP("/api/v1/email-auth/signup"),
        RESET("/api/v1/email-auth/reset-password"),
        CHANGE("/api/v1/members/password");

        fun body(password: String, other: String): String = when (this) {
            SIGNUP -> """{"email":"$other","password":"$password"}"""
            RESET -> """{"email":"a@b.com","code":"$other","newPassword":"$password"}"""
            CHANGE -> """{"currentPassword":"$other","newPassword":"$password"}"""
        }

        fun defaultOther(): String = when (this) {
            SIGNUP -> "a@b.com"
            RESET -> "123456"
            CHANGE -> "oldPassword123!"
        }
    }

    data class ViolationCase(
        val name: String,
        val endpoint: Endpoint,
        val password: String,
        val messages: List<String>,
        val other: String = endpoint.defaultOther()
    ) {
        override fun toString(): String = "${endpoint.name} - $name"
    }

    companion object {
        private const val EMAIL_AUTH_SIZE = "비밀번호는 최소 8자 이상이어야 합니다"
        private const val EMAIL_AUTH_PATTERN = "비밀번호는 영문, 숫자, 특수문자를 모두 포함해야 합니다"
        private const val CHANGE_PATTERN = "비밀번호는 8자 이상, 영문, 숫자, 특수문자를 포함해야 합니다"
        private const val SIGNUP_REQUIRED = "비밀번호는 필수입니다"
        private const val NEW_PASSWORD_REQUIRED = "새 비밀번호는 필수입니다"
        private const val CURRENT_PASSWORD_REQUIRED = "현재 비밀번호는 필수입니다"
        private const val EMAIL_FORMAT = "올바른 이메일 형식이 아닙니다"
        private const val CODE_FORMAT = "인증 코드는 6자리 숫자여야 합니다"

        private val PATTERN_ONLY_PASSWORDS = listOf(
            "공백 포함" to "Aa1! aaaa",
            "^ 포함" to "Aa1!^aaaa",
            "한글 포함" to "Aa1!가aaaa",
            "영문 없음" to "1234567!",
            "숫자 없음" to "Abcdefg!",
            "특수문자 없음" to "Abcdefg1"
        )

        @JvmStatic
        fun singleViolations(): List<ViolationCase> = listOf(
            ViolationCase("7자", Endpoint.SIGNUP, "Aa1!aaa", listOf(EMAIL_AUTH_SIZE)),
            ViolationCase("7자", Endpoint.RESET, "Aa1!aaa", listOf(EMAIL_AUTH_SIZE)),
            ViolationCase("7자", Endpoint.CHANGE, "Aa1!aaa", listOf(CHANGE_PATTERN))
        ) + PATTERN_ONLY_PASSWORDS.flatMap { (name, password) ->
            listOf(
                ViolationCase(name, Endpoint.SIGNUP, password, listOf(EMAIL_AUTH_PATTERN)),
                ViolationCase(name, Endpoint.RESET, password, listOf(EMAIL_AUTH_PATTERN)),
                ViolationCase(name, Endpoint.CHANGE, password, listOf(CHANGE_PATTERN))
            )
        }

        @JvmStatic
        fun multipleViolations(): List<ViolationCase> = listOf(
            ViolationCase("빈 값", Endpoint.SIGNUP, "", listOf(SIGNUP_REQUIRED, EMAIL_AUTH_SIZE, EMAIL_AUTH_PATTERN)),
            ViolationCase("공백 8자", Endpoint.SIGNUP, " ".repeat(8), listOf(SIGNUP_REQUIRED, EMAIL_AUTH_PATTERN)),
            ViolationCase("7자 + 이메일 형식 오류", Endpoint.SIGNUP, "Aa1!aaa", listOf(EMAIL_FORMAT, EMAIL_AUTH_SIZE), "abc"),
            ViolationCase(
                "빈 값", Endpoint.RESET, "", listOf(NEW_PASSWORD_REQUIRED, EMAIL_AUTH_SIZE, EMAIL_AUTH_PATTERN)
            ),
            ViolationCase("7자 + 코드 형식 오류", Endpoint.RESET, "Aa1!aaa", listOf(CODE_FORMAT, EMAIL_AUTH_SIZE), "12"),
            ViolationCase("빈 값", Endpoint.CHANGE, "", listOf(NEW_PASSWORD_REQUIRED, CHANGE_PATTERN)),
            ViolationCase(
                "현재 비밀번호와 새 비밀번호 모두 빈 값", Endpoint.CHANGE, "",
                listOf(CURRENT_PASSWORD_REQUIRED, NEW_PASSWORD_REQUIRED, CHANGE_PATTERN), ""
            )
        )
    }
}
