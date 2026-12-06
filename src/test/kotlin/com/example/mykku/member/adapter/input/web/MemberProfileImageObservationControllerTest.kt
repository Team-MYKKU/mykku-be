package com.example.mykku.member.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.observation.ProfileImageObservationAdapter
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.http.ContentType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders

@DisplayName("프로필 이미지 관측 - 프로필 수정·탈퇴 응답은 그대로이고 저장 뒤 외부 호스트 WARN, 끊긴 자사 URL INFO만 더한다 (SEC-19·BUG-30)")
class MemberProfileImageObservationControllerTest : BaseControllerTest() {

    @Test
    fun `JSON으로 외부 호스트 URL을 저장하면 200 그대로이고 분류와 호스트만 WARN으로 남긴다`() {
        val member = createAndSaveMember(profileImage = "")

        val warnings = captured(Level.WARN) {
            patchJson(member.id, """{"profileImage":"https://example.com/p.png?sig=abc"}""").then().statusCode(200)
        }

        assertThat(warnings).containsExactly(
            "자사 호스트가 아닌 프로필 이미지 URL을 저장했습니다: memberPk=${member.id}, category=OTHER, host=example.com"
        )
        assertThat(memberJpaRepository.findById(member.id).orElseThrow().profileImage)
            .isEqualTo("https://example.com/p.png?sig=abc")
    }

    @Test
    fun `자사 업로드 프로필 이미지를 다른 URL로 바꾸면 끊긴 이전 URL을 INFO로 남기고 지우지 않는다`() {
        val member = createAndSaveMember(profileImage = OWN_PROFILE_IMAGE)

        val infos = captured(Level.INFO) {
            patchJson(member.id, """{"profileImage":"https://example.com/new.png"}""").then().statusCode(200)
        }

        assertThat(infos).containsExactly(
            "프로필 이미지 교체로 끊긴 업로드 이미지는 지우지 않습니다: memberPk=${member.id}, previous=$OWN_PROFILE_IMAGE"
        )
        assertThat(awaitDeletedImageUrls()).isEmpty()
    }

    @Test
    fun `자사 업로드 프로필 이미지가 있는 회원이 탈퇴하면 204 그대로이고 그 URL을 INFO로 남기며 지우지 않는다`() {
        val member = createAndSaveMember(profileImage = OWN_PROFILE_IMAGE)

        val infos = captured(Level.INFO) {
            RestAssured.given().header(HttpHeaders.AUTHORIZATION, getBearerToken(member.id))
                .delete("/api/v1/members/me").then().statusCode(204)
        }

        assertThat(infos).containsExactly(
            "탈퇴 회원의 업로드 프로필 이미지는 지우지 않습니다: memberPk=${member.id}, profileImage=$OWN_PROFILE_IMAGE"
        )
        assertThat(awaitDeletedImageUrls()).isEmpty()
    }

    @Test
    fun `관측 호출 전에 닉네임 형식 오류(MB102)로 끝나면 관측 로그를 남기지 않고 프로필 이미지가 그대로다`() {
        val member = createAndSaveMember(profileImage = OWN_PROFILE_IMAGE)

        val logs = listOf(Level.WARN, Level.INFO).map { level ->
            captured(level) {
                patchJson(member.id, """{"nickname":"닉!","profileImage":"https://example.com/new.png"}""")
                    .then().statusCode(400)
            }
        }

        assertThat(logs).containsOnly(emptyList())
        assertThat(memberJpaRepository.findById(member.id).orElseThrow().profileImage).isEqualTo(OWN_PROFILE_IMAGE)
    }

    private fun captured(level: Level, request: () -> Unit): List<String> =
        LogCapture(ProfileImageObservationAdapter::class.java).use { logs ->
            request()
            logs.messages(level)
        }

    private fun patchJson(memberPk: Long, body: String) =
        RestAssured.given()
            .header(HttpHeaders.AUTHORIZATION, getBearerToken(memberPk))
            .contentType(ContentType.JSON)
            .body(body)
            .patch("/api/v1/members/me")

    private companion object {
        const val OWN_PROFILE_IMAGE = "https://test/profile-images/own.png"
    }
}
