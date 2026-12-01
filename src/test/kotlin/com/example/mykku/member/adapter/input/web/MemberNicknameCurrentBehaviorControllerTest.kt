package com.example.mykku.member.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.exception.MemberErrorCode
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("현재 동작 - 닉네임 중복 검사는 프로필 수정에만 있고 DB 콜레이션으로 비교해 본인 닉네임의 대소문자만 바꿔도 409 MB301이다 (BUG-28)")
class MemberNicknameCurrentBehaviorControllerTest : BaseControllerTest() {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = [TAKEN_NICKNAME, "MYKKU"])
    fun `프로필 설정은 닉네임 중복을 검사하지 않아 다른 회원 닉네임과 같거나 대소문자만 다른 닉네임도 200으로 저장한다`(nickname: String) {
        val other = saveMember("takennick", TAKEN_NICKNAME)
        val otherBefore = storedRow(other)
        val member = createAndSaveEmailMember("setup-nickname@example.com", "encoded-password")

        jsonRequest(member.id, mapOf("memberId" to "setupnick", "nickname" to nickname))
            .post("/api/v1/members/setup-profile")
            .then()
            .statusCode(200)
            .body("data.memberId", equalTo("setupnick"))
            .body("data.nickname", equalTo(nickname))

        assertThat(storedRow(member).take(2)).containsExactly("setupnick", nickname)
        assertThat(storedRow(other)).isEqualTo(otherBefore)
    }

    @Test
    fun `JSON 프로필 수정으로 본인 닉네임의 대소문자만 바꾸면 본인 행과 겹쳐 409 MB301이고 회원 행이 그대로다`() {
        saveMember("bystander", BYSTANDER_NICKNAME)
        val member = saveMember("selfcase", TAKEN_NICKNAME)
        val before = storedRow(member)

        assertNicknameConflict(jsonRequest(member.id, mapOf("nickname" to "mykku")).patch(ME))

        assertThat(storedRow(member)).isEqualTo(before)
    }

    @Test
    fun `multipart 프로필 수정으로 본인 닉네임의 대소문자만 바꿔도 409 MB301이고 이미지를 올리지 않으며 회원 행이 그대로다`() {
        saveMember("bystander", BYSTANDER_NICKNAME)
        val member = saveMember("selfmulti", TAKEN_NICKNAME)
        val before = storedRow(member)

        assertNicknameConflict(multipartNicknameWithImage(member.id, "MYKKU").patch(ME))

        assertThat(testImageUploadService.uploadedUrls).isEmpty()
        assertThat(storedRow(member)).isEqualTo(before)
    }

    @Test
    fun `프로필 수정으로 다른 회원 닉네임의 대소문자 변형을 보내도 409 MB301이고 두 회원 행이 그대로다`() {
        val other = saveMember("othercase", TAKEN_NICKNAME)
        val member = saveMember("mecase", BYSTANDER_NICKNAME)
        val before = listOf(storedRow(other), storedRow(member))

        assertNicknameConflict(jsonRequest(member.id, mapOf("nickname" to "mYkKu")).patch(ME))

        assertThat(listOf(storedRow(other), storedRow(member))).isEqualTo(before)
    }

    private fun saveMember(memberId: String, nickname: String): MemberJpaEntity = createAndSaveMember(
        memberId = memberId,
        nickname = nickname,
        email = "$memberId@example.com",
        socialId = "$memberId-social",
        profileImage = "https://example.com/$memberId.png"
    )

    private fun storedRow(member: MemberJpaEntity): List<Any?> = memberJpaRepository.findById(member.id).orElseThrow()
        .let { listOf(it.memberId, it.nickname, it.profileImage, it.updatedAt) }

    private fun jsonRequest(memberPk: Long, body: Map<String, String>): RequestSpecification =
        RestAssured.given()
            .header("Authorization", getBearerToken(memberPk))
            .contentType(ContentType.JSON)
            .body(body)

    private fun multipartNicknameWithImage(memberPk: Long, nickname: String): RequestSpecification =
        RestAssured.given()
            .header("Authorization", getBearerToken(memberPk))
            .contentType(ContentType.MULTIPART)
            .multiPart(
                MultiPartSpecBuilder("""{"nickname":"$nickname"}""")
                    .controlName("request").mimeType("application/json").charset("UTF-8").build()
            )
            .multiPart("profileImage", "profile.jpg", "image data".toByteArray(), "image/jpeg")

    private fun assertNicknameConflict(response: Response) {
        val error = MemberErrorCode.NICKNAME_ALREADY_EXISTS
        response.then()
            .statusCode(error.status.value())
            .body("code", equalTo(error.code))
            .body("message", equalTo(error.message))
    }

    companion object {
        private const val ME = "/api/v1/members/me"
        private const val TAKEN_NICKNAME = "Mykku"
        private const val BYSTANDER_NICKNAME = "Fandom"
    }
}
