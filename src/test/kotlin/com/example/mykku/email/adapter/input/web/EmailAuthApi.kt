package com.example.mykku.email.adapter.input.web

import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.email.domain.VerificationPurpose
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.equalTo
import java.util.UUID

object EmailAuthApi {

    private const val BASE_PATH = "/api/v1/email-auth"

    private const val CODE_SPACE = 1_000_000

    fun sendCode(email: String, purpose: VerificationPurpose, headers: Map<String, String> = emptyMap()): Response =
        post("send-code", mapOf("email" to email, "purpose" to purpose.name), headers)

    fun verifyCode(
        email: String,
        code: String,
        purpose: VerificationPurpose,
        headers: Map<String, String> = emptyMap()
    ): Response = post("verify-code", mapOf("email" to email, "code" to code, "purpose" to purpose.name), headers)

    fun signup(email: String, password: String): Response =
        post("signup", mapOf("email" to email, "password" to password))

    fun login(email: String, password: String): Response =
        post("login", mapOf("email" to email, "password" to password))

    fun resetPassword(
        email: String,
        code: String,
        newPassword: String,
        headers: Map<String, String> = emptyMap()
    ): Response = post("reset-password", mapOf("email" to email, "code" to code, "newPassword" to newPassword), headers)

    fun sendTemporaryPassword(email: String, headers: Map<String, String> = emptyMap()): Response =
        post("send-temporary-password", mapOf("email" to email), headers)

    fun uniqueEmail(tag: String): String = "$tag-${UUID.randomUUID().toString().take(8)}@example.com"

    fun wrongCodeFor(code: String, offset: Int = 1): String =
        ((code.toInt() + offset) % CODE_SPACE).toString().padStart(code.length, '0')

    private fun post(path: String, body: Map<String, String>, headers: Map<String, String> = emptyMap()): Response =
        RestAssured.given()
            .contentType(ContentType.JSON)
            .headers(headers)
            .body(body)
            .`when`()
            .post("$BASE_PATH/$path")
}

fun Response.assertError(errorCode: DomainErrorCode): ValidatableResponse =
    then()
        .statusCode(errorCode.status.value())
        .body("code", equalTo(errorCode.code))
        .body("message", equalTo(errorCode.message))
