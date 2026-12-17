package com.example.mykku.notification.support

import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response

object CommunityApi {

    private const val AUTHORIZATION = "Authorization"

    fun likeFeed(authorization: String, feedId: Long): Response =
        RestAssured.given().header(AUTHORIZATION, authorization)
            .`when`().post("/api/v1/likes/feeds/{feedId}", feedId)

    fun unlikeFeed(authorization: String, feedId: Long): Response =
        RestAssured.given().header(AUTHORIZATION, authorization)
            .`when`().delete("/api/v1/likes/feeds/{feedId}", feedId)

    fun comment(authorization: String, feedId: Long, content: String, parentCommentId: Long? = null): Response =
        RestAssured.given().header(AUTHORIZATION, authorization)
            .contentType(ContentType.JSON)
            .body(mapOf("content" to content, "parentCommentId" to parentCommentId))
            .`when`().post("/api/v1/feeds/{feedId}/comments", feedId)

    fun notifications(authorization: String): List<Map<String, Any?>> =
        okGet("/api/v1/notifications", authorization).path("data.content")

    fun unreadNotifications(authorization: String): List<Map<String, Any?>> =
        okGet("/api/v1/notifications/unread", authorization).path("data.content")

    fun unreadCount(authorization: String): Int =
        okGet("/api/v1/notifications/unread/count", authorization).path("data")

    private fun okGet(path: String, authorization: String): Response =
        RestAssured.given().header(AUTHORIZATION, authorization)
            .`when`().get(path)
            .then().statusCode(200)
            .extract().response()
}
