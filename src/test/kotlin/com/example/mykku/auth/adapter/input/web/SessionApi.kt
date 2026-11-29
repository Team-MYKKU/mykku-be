package com.example.mykku.auth.adapter.input.web

import com.example.mykku.util.JwtTestTokens
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.springframework.http.HttpHeaders

object SessionApi {

    fun refresh(refreshToken: String, headers: Map<String, String> = emptyMap()): Response =
        json().headers(headers).body(mapOf("refreshToken" to refreshToken)).`when`().post("/api/v1/auth/refresh")

    fun logout(accessToken: String, deviceId: String): Response =
        authorized(accessToken).body(mapOf("deviceId" to deviceId)).`when`().post("/api/v1/auth/logout")

    fun myProfile(accessToken: String): Response =
        authorized(accessToken).`when`().get("/api/v1/members/me")

    fun changePassword(accessToken: String, currentPassword: String, newPassword: String): Response =
        authorized(accessToken)
            .body(mapOf("currentPassword" to currentPassword, "newPassword" to newPassword))
            .`when`()
            .put("/api/v1/members/password")

    fun tokensOf(response: Response): IssuedTokens =
        IssuedTokens(response.path("data.accessToken"), response.path("data.refreshToken"))

    private fun authorized(accessToken: String): RequestSpecification =
        json().header(HttpHeaders.AUTHORIZATION, JwtTestTokens.bearer(accessToken))

    private fun json(): RequestSpecification = RestAssured.given().contentType(ContentType.JSON)

    data class IssuedTokens(val access: String, val refresh: String)
}
