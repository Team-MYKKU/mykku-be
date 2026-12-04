package com.example.mykku.member.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.image.exception.ImageErrorCode
import com.example.mykku.image.exception.ImageException
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.exception.MemberErrorCode
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType

@DisplayName("프로필 수정 - 프로필 이미지를 올린 뒤 실패한 요청의 응답·회원 행과 에러 코드 우선순위 (BUG-22·BUG-30)")
class MemberProfileImageCompensationControllerTest : BaseControllerTest() {

    @Test
    @DisplayName("multipart 프로필 수정 - 이미지를 올린 뒤 닉네임 형식이 틀리면 400 MB102 그대로이고 회원 행이 그대로다")
    fun `업로드 뒤 닉네임 형식 오류 응답`() {
        val member = saveMember()
        val before = storedRow(member)

        val response = patchProfile(member.id, "닉네임!")

        assertErrorBody(response, MemberErrorCode.MEMBER_NICKNAME_INVALID_FORMAT)
        assertThat(testImageUploadService.uploadedUrls).hasSize(1)
        assertThat(storedRow(member)).isEqualTo(before)
    }

    @Test
    @DisplayName("multipart 프로필 수정 - 이미지와 닉네임이 함께 틀리면 업로드가 먼저라 이미지 오류(IM103)가 MB102보다 먼저 나온다")
    fun `이미지와 닉네임 함께 오류 우선순위`() {
        val member = saveMember()
        val before = storedRow(member)
        testImageUploadService.failUploads(ImageException.imageInvalidFormat())

        val response = patchProfile(member.id, "닉네임!")

        assertErrorBody(response, ImageErrorCode.IMAGE_INVALID_FORMAT)
        assertThat(storedRow(member)).isEqualTo(before)
    }

    @Test
    @DisplayName("multipart 프로필 수정 - 이미지와 올바른 닉네임이면 200이고 올린 URL이 프로필 이미지로 저장된다")
    fun `업로드 성공 응답과 저장`() {
        val member = saveMember()

        val response = patchProfile(member.id, "새닉네임")

        val uploaded = testImageUploadService.uploadedUrls.single()
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.jsonPath().getString("data.profileImage")).isEqualTo(uploaded)
        assertThat(storedRow(member)[1]).isEqualTo(uploaded)
    }

    @Test
    @DisplayName("multipart 프로필 수정 - 이미지를 올린 뒤 MB102로 롤백되면 이 요청이 올린 이미지만 지우고 원래 프로필 이미지 URL은 지우지 않는다")
    fun `MB102로 롤백되면 올린 프로필 이미지 보상 삭제`() {
        val member = saveMember()

        patchProfile(member.id, "닉네임!")

        assertThat(testImageUploadService.uploadedUrls).hasSize(1)
        assertThat(testImageUploadService.deletedUrls).isEqualTo(testImageUploadService.uploadedUrls)
        assertThat(testImageUploadService.deletedUrls).doesNotContain(ORIGINAL_PROFILE_IMAGE)
    }

    @Test
    @DisplayName("multipart 프로필 수정 - 커밋되면 올린 프로필 이미지를 지우지 않는다")
    fun `커밋되면 프로필 이미지 보상 삭제 없음`() {
        val member = saveMember()

        patchProfile(member.id, "새닉네임")

        assertThat(testImageUploadService.uploadedUrls).hasSize(1)
        assertThat(awaitDeletedImageUrls()).isEmpty()
    }

    private fun saveMember(): MemberJpaEntity = createAndSaveMember(
        memberId = "profilecomp",
        nickname = "원래닉네임",
        email = "profilecomp@example.com",
        socialId = "profilecomp-social",
        profileImage = ORIGINAL_PROFILE_IMAGE
    )

    private fun patchProfile(memberPk: Long, nickname: String): Response =
        RestAssured.given()
            .header(HttpHeaders.AUTHORIZATION, getBearerToken(memberPk))
            .contentType(ContentType.MULTIPART)
            .multiPart(nicknamePart(nickname))
            .multiPart("profileImage", "profile.jpg", "image data".toByteArray(), "image/jpeg")
            .patch("/api/v1/members/me")

    private fun nicknamePart(nickname: String) =
        MultiPartSpecBuilder("""{"nickname":"$nickname"}""")
            .controlName("request")
            .mimeType(MediaType.APPLICATION_JSON_VALUE)
            .charset("UTF-8")
            .build()

    private fun assertErrorBody(response: Response, errorCode: DomainErrorCode) {
        val expected = """{"code":"${errorCode.code}","message":"${errorCode.message}"}"""
        assertThat(response.statusCode).isEqualTo(errorCode.status.value())
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), Charsets.UTF_8)).isEqualTo(expected)
    }

    private fun storedRow(member: MemberJpaEntity): List<Any?> = memberJpaRepository.findById(member.id).orElseThrow()
        .let { listOf(it.nickname, it.profileImage, it.updatedAt) }

    private companion object {
        const val ORIGINAL_PROFILE_IMAGE = "https://example.com/original-profile.png"
    }
}
