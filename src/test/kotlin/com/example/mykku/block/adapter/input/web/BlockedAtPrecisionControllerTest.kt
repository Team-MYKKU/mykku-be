package com.example.mykku.block.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.DatetimeSecondColumn
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("차단 등록 응답과 차단 목록의 blockedAt 관계(초 단위 저장) 통합 테스트")
class BlockedAtPrecisionControllerTest : BaseControllerTest() {

    @Test
    @DisplayName(
        "현재 동작: 사용자 차단 목록의 blockedAt은 차단 응답의 blockedAt(저장 전 서버 시각)을 " +
            "초 단위 DATETIME 열에 반올림해 저장한 값이다"
    )
    fun `getMemberBlocks - 현재 동작 - 목록 blockedAt은 차단 응답 blockedAt을 초 단위로 반올림한 값이다`() {
        val viewer = saveMember("viewer")
        val target = saveMember("target")

        val created = post(viewer, "/api/v1/blocks/members", mapOf("memberId" to target.memberId))
        val listed = get(viewer, "/api/v1/blocks/members")

        assertThat(listed.path<Int>("data.blocks[0].id")).isEqualTo(created.path<Int>("data.id"))
        assertThat(blockedAtOf(listed, "data.blocks[0].blockedAt"))
            .isEqualTo(DatetimeSecondColumn.storedValueOf(blockedAtOf(created, "data.blockedAt")))
    }

    @Test
    @DisplayName(
        "현재 동작: 키워드 차단 목록의 blockedAt은 키워드 차단 응답의 blockedAt(저장 전 서버 시각)을 " +
            "초 단위 DATETIME 열에 반올림해 저장한 값이다"
    )
    fun `getKeywordBlocks - 현재 동작 - 목록 blockedAt은 차단 응답 blockedAt을 초 단위로 반올림한 값이다`() {
        val viewer = saveMember("viewer")

        val created = post(viewer, "/api/v1/blocks/keywords", mapOf("keyword" to "spoiler"))
        val listed = get(viewer, "/api/v1/blocks/keywords")

        assertThat(listed.path<Int>("data.blocks[0].id")).isEqualTo(created.path<Int>("data.id"))
        assertThat(blockedAtOf(listed, "data.blocks[0].blockedAt"))
            .isEqualTo(DatetimeSecondColumn.storedValueOf(blockedAtOf(created, "data.blockedAt")))
    }

    private fun post(member: MemberJpaEntity, path: String, body: Map<String, String?>): ExtractableResponse<Response> =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .contentType(ContentType.JSON)
            .body(body)
            .`when`()
            .post(path)
            .then()
            .statusCode(201)
            .extract()

    private fun get(member: MemberJpaEntity, path: String): ExtractableResponse<Response> =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .get(path)
            .then()
            .statusCode(200)
            .extract()

    private fun blockedAtOf(response: ExtractableResponse<Response>, path: String): LocalDateTime =
        LocalDateTime.parse(response.path<String>(path))

    private fun saveMember(name: String): MemberJpaEntity = createAndSaveMember(
        memberId = name,
        nickname = name,
        email = "$name@example.com",
        socialId = "social-$name"
    )
}
