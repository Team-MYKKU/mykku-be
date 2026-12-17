package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.domain.requirePersistedId
import io.restassured.RestAssured
import io.restassured.http.Method
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("옮길 피드 GET(게시판별 피드 3개·댓글 목록)의 다른 메서드·OPTIONS 응답 현재 동작 (P36-③ ARCH-16·19 ④ 기준)")
class MovedFeedGetRouteCurrentBehaviorTest : BaseControllerTest() {

    @Test
    @DisplayName("옮길 경로에 정의되지 않은 메서드와 OPTIONS를 보내면 상태·code·Allow 메서드 집합이 지금과 같다(순서는 Spring이 보장하지 않음)")
    fun `옮길 경로의 메서드별 응답`() {
        val member = createAndSaveMember()
        val boardId = requirePersistedId(createAndSaveBoard().id, "BoardJpaEntity")
        val paths = listOf(
            "/api/v1/boards/$boardId/feeds",
            "/api/v1/boards/$boardId/feeds/popular",
            "/api/v1/boards/$boardId/feeds/pinned",
            "/api/v1/feeds/999999/comments"
        )

        val observed = paths.flatMap { path -> METHODS.map { observe(member.id, it, path) } }

        assertThat(observed).containsExactlyElementsOf(EXPECTED)
    }

    private fun observe(memberPk: Long, method: Method, path: String): String {
        val response = RestAssured.given().headers(createAuthHeaders(memberPk))
            .`when`().request(method, path).then().extract()
        val code = if (method == Method.OPTIONS) "-" else response.path<String?>("code") ?: "-"
        val allow = response.header("Allow")?.split(",")?.sorted()?.joinToString(",")
        return "${path.substringAfterLast("/")} $method ${response.statusCode()} $code $allow"
    }

    private companion object {
        val METHODS = listOf(Method.POST, Method.PUT, Method.PATCH, Method.DELETE, Method.OPTIONS)
        val EXPECTED = listOf(
            "feeds POST 405 C202 null",
            "feeds PUT 405 C202 null",
            "feeds PATCH 405 C202 null",
            "feeds DELETE 405 C202 null",
            "feeds OPTIONS 200 - GET,HEAD,OPTIONS",
            "popular POST 405 C202 null",
            "popular PUT 405 C202 null",
            "popular PATCH 405 C202 null",
            "popular DELETE 405 C202 null",
            "popular OPTIONS 200 - GET,HEAD,OPTIONS",
            "pinned POST 405 C202 null",
            "pinned PUT 405 C202 null",
            "pinned PATCH 405 C202 null",
            "pinned DELETE 405 C202 null",
            "pinned OPTIONS 200 - GET,HEAD,OPTIONS",
            "comments POST 415 C203 null",
            "comments PUT 405 C202 null",
            "comments PATCH 405 C202 null",
            "comments DELETE 405 C202 null",
            "comments OPTIONS 200 - GET,HEAD,OPTIONS,POST"
        )
    }
}
