package com.example.mykku.block.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("닉네임을 정하지 않은 회원 차단의 생성 응답·목록 닉네임 차이 현재 동작 실서버 테스트 (MAINT-10)")
class BlockedMemberNicknameControllerTest : BaseControllerTest() {

    @Test
    @DisplayName(
        "현재 동작 - 아이디만 있고 닉네임이 없는 회원을 차단하면 생성 응답의 blockedMemberNickname은 null이고 " +
            "같은 차단 기록이 목록에서는 빈 문자열이다"
    )
    fun `blockMember - 현재 동작 - 닉네임 없는 회원은 생성 응답 null 목록 빈 문자열이다`() {
        val viewer = createAndSaveMember(memberId = "viewer", email = "viewer@example.com", socialId = "viewer-social")
        createAndSaveEmailMember(email = "nonick@example.com", password = "pw", memberId = "nonick")

        val created = block(viewer, "nonick")
        val listed = list(viewer)

        assertThat(created.statusCode).isEqualTo(201)
        assertThat(maskedBody(created)).isEqualTo(
            """{"message":"사용자를 차단했습니다.","data":{"id":1,"blockedMemberId":"nonick",""" +
                """"blockedMemberNickname":null,"blockedMemberProfileImage":"","blockedAt":"<time>"}}"""
        )
        assertThat(listed.statusCode).isEqualTo(200)
        assertThat(maskedBody(listed)).isEqualTo(
            """{"message":"차단한 사용자 목록을 조회했습니다.","data":{"blocks":[{"id":1,"blockedMemberId":"nonick",""" +
                """"blockedMemberNickname":"","blockedMemberProfileImage":"","blockedAt":"<time>"}],""" +
                """"totalCount":1,"hasNext":false}}"""
        )
    }

    private fun block(viewer: MemberJpaEntity, memberId: String): Response =
        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .contentType(ContentType.JSON)
            .body(BlockMemberRequest(memberId = memberId))
            .`when`()
            .post("/api/v1/blocks/members")

    private fun list(viewer: MemberJpaEntity): Response =
        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .get("/api/v1/blocks/members")

    private fun maskedBody(response: Response): String =
        String(response.asByteArray(), UTF_8).replace(BLOCKED_AT, "\"blockedAt\":\"<time>\"")

    private companion object {
        val BLOCKED_AT = Regex("\"blockedAt\":\"[^\"]*\"")
    }
}
