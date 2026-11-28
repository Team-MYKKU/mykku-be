package com.example.mykku.member.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.input.web.dto.ChangeMemberIdRequest
import com.example.mykku.member.adapter.input.web.dto.ChangePasswordRequest
import com.example.mykku.member.adapter.input.web.dto.CheckMemberIdRequest
import com.example.mykku.member.adapter.input.web.dto.SetupProfileRequest
import com.example.mykku.member.adapter.input.web.dto.UpdateProfileRequest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.util.MultipartParts
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import io.restassured.specification.MultiPartSpecification
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.hamcrest.Matchers.startsWith
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder

@DisplayName("MemberController 통합 테스트")
class MemberControllerTest : BaseControllerTest() {

    companion object {
        private const val UPLOADED_PROFILE_IMAGE_URL_PREFIX =
            "https://test-bucket.s3.amazonaws.com/profile-images/test-image"
        private const val OTHER_MEMBER_ID = "othermember"
        private const val OTHER_NICKNAME = "다른회원"
    }

    private val passwordEncoder = BCryptPasswordEncoder()

    private fun createMemberWithPassword(
        memberId: String = "testuser",
        nickname: String = "테스트유저",
        email: String = "test@example.com",
        password: String = "oldPassword123!"
    ): MemberJpaEntity {
        val member = MemberJpaEntity(
            memberId = memberId,
            nickname = nickname,
            email = email,
            socialId = email,
            provider = SocialProvider.EMAIL,
            role = null,
            profileImage = "",
            password = passwordEncoder.encode(password)
        )
        return memberJpaRepository.save(member)
    }

    private fun nicknamePart(nickname: String) = requestPart("""{"nickname":"$nickname"}""")

    @Test
    @DisplayName("내 프로필 조회 - 정상 케이스")
    fun `getMyProfile - 정상적으로 내 프로필을 조회한다`() {
        saveOtherMember(role = saveRole("다른 칭호"))
        val role = roleJpaRepository.save(RoleJpaEntity(name = "일반 덕후", description = "테스트용 칭호"))
        val member = createAndSaveMember(
            nickname = "테스터",
            email = "test@example.com",
            role = role
        )
        val authHeader = getBearerToken(member.id)

        RestAssured.given()
            .header("Authorization", authHeader)
            .`when`()
            .get("/api/v1/members/me")
            .then()
            .statusCode(200)
            .body("message", equalTo("프로필 조회 성공"))
            .body("data.nickname", equalTo("테스터"))
            .body("data.email", equalTo("test@example.com"))
            .hasAccountFields(role = role, provider = "GOOGLE", emailVerified = false)
    }

    @Test
    @DisplayName("내 프로필 조회 - 인증되지 않은 사용자")
    fun `getMyProfile - 인증되지 않은 사용자는 프로필을 조회할 수 없다`() {
        RestAssured.given()
            .`when`()
            .get("/api/v1/members/me")
            .then()
            .statusCode(401)
    }

    @Test
    @DisplayName("프로필 수정 - 정상 케이스")
    fun `updateProfile - 정상적으로 프로필을 수정한다`() {
        val other = saveOtherMember()
        val member = createAndSaveMember(
            nickname = "원래닉네임",
            email = "member2@example.com"
        )
        val authHeader = getBearerToken(member.id)
        val request = UpdateProfileRequest(
            nickname = "새닉네임",
            profileImage = "https://example.com/new-image.jpg"
        )

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(200)
            .body("message", equalTo("프로필이 수정되었습니다"))
            .body("data.nickname", equalTo("새닉네임"))
            .assertStoredProfile(member, other, nickname = "새닉네임", profileImage = "https://example.com/new-image.jpg")
    }

    @Test
    @DisplayName("프로필 수정 - 대표 칭호가 있는 회원의 응답 role")
    fun `updateProfile - 대표 칭호가 있는 회원이 수정하면 응답 role에 그 회원의 대표 칭호를 담는다`() {
        saveOtherMember(role = saveRole("다른 칭호"))
        val role = saveRole("대표 칭호")
        val member = createAndSaveMember(nickname = "칭호회원", role = role)

        jsonRequest(member.id, UpdateProfileRequest(nickname = "칭호새닉", profileImage = null))
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(200)
            .body("data.nickname", equalTo("칭호새닉"))
            .hasRole(role)
    }

    @Test
    @DisplayName("프로필 수정 - 인증되지 않은 사용자")
    fun `updateProfile - 인증되지 않은 사용자는 프로필을 수정할 수 없다`() {
        val request = UpdateProfileRequest(
            nickname = "새닉네임",
            profileImage = null
        )

        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(401)
    }

    @Test
    @DisplayName("프로필 수정 - 닉네임 중복")
    fun `updateProfile - 이미 존재하는 닉네임으로 수정할 수 없다`() {
        createAndSaveMember(
            memberId = "existing",
            nickname = "중복닉네임",
            email = "existing@example.com",
            socialId = "existing123"
        )
        val member = createAndSaveMember(
            memberId = "member3",
            nickname = "원래닉네임",
            email = "member3@example.com",
            socialId = "member3123"
        )
        val authHeader = getBearerToken(member.id)
        val request = UpdateProfileRequest(
            nickname = "중복닉네임",
            profileImage = null
        )

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(409)
            .body("code", equalTo(MemberErrorCode.NICKNAME_ALREADY_EXISTS.code))
        assertMemberUnchanged(member)
    }

    @Test
    @DisplayName("프로필 수정(multipart) - 닉네임과 이미지 파일 동시 수정")
    fun `updateProfileWithImage - multipart로 닉네임과 프로필 이미지를 함께 수정한다`() {
        val member = createAndSaveMember(
            memberId = "multipart1",
            nickname = "멀티하나",
            email = "multipart1@example.com",
            socialId = "multipart1",
            profileImage = "https://example.com/old-image.jpg"
        )

        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .contentType(ContentType.MULTIPART)
            .multiPart(nicknamePart("멀티새닉"))
            .multiPart("profileImage", "dummy.jpg", "image data".toByteArray(), "image/jpeg")
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(200)
            .body("message", equalTo("프로필이 수정되었습니다"))
            .body("data.nickname", equalTo("멀티새닉"))
            .body("data.profileImage", startsWith(UPLOADED_PROFILE_IMAGE_URL_PREFIX))
    }

    @Test
    @DisplayName("프로필 수정(multipart) - 이미지 파일만 전송")
    fun `updateProfileWithImage - request 파트 없이 이미지 파일만 전송하면 닉네임은 유지된다`() {
        val member = createAndSaveMember(
            memberId = "multipart2",
            nickname = "멀티둘",
            email = "multipart2@example.com",
            socialId = "multipart2",
            profileImage = "https://example.com/old-image.jpg"
        )

        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .contentType(ContentType.MULTIPART)
            .multiPart("profileImage", "dummy.jpg", "image data".toByteArray(), "image/jpeg")
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(200)
            .body("data.nickname", equalTo("멀티둘"))
            .body("data.profileImage", startsWith(UPLOADED_PROFILE_IMAGE_URL_PREFIX))
    }

    @Test
    @DisplayName("프로필 수정(multipart) - 닉네임만 전송")
    fun `updateProfileWithImage - 파일 없이 닉네임만 전송하면 기존 프로필 이미지가 유지된다`() {
        val member = createAndSaveMember(
            memberId = "multipart3",
            nickname = "멀티셋",
            email = "multipart3@example.com",
            socialId = "multipart3",
            profileImage = "https://example.com/keep-image.jpg"
        )

        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .contentType(ContentType.MULTIPART)
            .multiPart(nicknamePart("닉만변경"))
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(200)
            .body("data.nickname", equalTo("닉만변경"))
            .body("data.profileImage", equalTo("https://example.com/keep-image.jpg"))
    }

    @Test
    @DisplayName("프로필 수정(multipart) - 인증되지 않은 사용자")
    fun `updateProfileWithImage - 인증되지 않은 사용자는 multipart로 프로필을 수정할 수 없다`() {
        RestAssured.given()
            .contentType(ContentType.MULTIPART)
            .multiPart(nicknamePart("새닉네임"))
            .multiPart("profileImage", "dummy.jpg", "image data".toByteArray(), "image/jpeg")
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(401)
    }

    @Test
    @DisplayName("프로필 수정(multipart) - 빈 이미지 파일과 request 파트의 이미지 URL")
    fun `updateProfileWithImage - 빈 이미지 파일은 무시하고 request 파트의 profileImage URL을 적용한다`() {
        val member = createAndSaveMember(nickname = "빈파일", profileImage = "https://example.com/old-image.jpg")
        val urlPart = requestPart("""{"profileImage":"https://example.com/from-request.jpg"}""")

        multipartRequest(member.id, urlPart, MultipartParts.emptyImage("profileImage"))
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(200)
            .body("data.nickname", equalTo("빈파일"))
            .body("data.profileImage", equalTo("https://example.com/from-request.jpg"))

        assertThat(reloaded(member).profileImage).isEqualTo("https://example.com/from-request.jpg")
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("프로필 수정(multipart) - request 파트 닉네임 10자 초과")
    fun `updateProfileWithImage - request 파트 닉네임이 10자를 넘으면 업로드 없이 C101로 거부한다`() {
        val member = createAndSaveMember(nickname = "원래닉네임")

        multipartRequest(member.id, nicknamePart("가".repeat(11)), MultipartParts.image("profileImage", "new.jpg"))
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))

        assertThat(reloaded(member).nickname).isEqualTo("원래닉네임")
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("프로필 수정(multipart) - request 파트 Content-Type이 text/plain")
    fun `updateProfileWithImage - request 파트 Content-Type이 JSON이 아니면 업로드 없이 415 C203으로 거부한다`() {
        val member = createAndSaveMember(nickname = "원래닉네임")
        val textPart = requestPart("""{"nickname":"새닉네임"}""", "text/plain")

        multipartRequest(member.id, textPart, MultipartParts.image("profileImage", "new.jpg"))
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(415)
            .body("code", equalTo(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE.code))

        assertThat(reloaded(member).nickname).isEqualTo("원래닉네임")
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("프로필 수정 - 프로필 이미지 URL 길이 초과")
    fun `updateProfile - 프로필 이미지 URL이 255자를 초과하면 수정할 수 없다`() {
        val member = createAndSaveMember(
            memberId = "longurl",
            nickname = "긴유알엘",
            email = "longurl@example.com",
            socialId = "longurl"
        )
        val request = UpdateProfileRequest(
            nickname = null,
            profileImage = "https://example.com/" + "a".repeat(240)
        )

        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
    }

    @Test
    @DisplayName("프로필 수정 - 프로필 이미지가 URL 형식이 아님")
    fun `updateProfile - 프로필 이미지가 http로 시작하지 않으면 수정할 수 없다`() {
        val member = createAndSaveMember(
            memberId = "notaurl",
            nickname = "형식오류",
            email = "notaurl@example.com",
            socialId = "notaurl"
        )
        val request = UpdateProfileRequest(
            nickname = null,
            profileImage = "dummy.jpg"
        )

        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
    }

    @Test
    @DisplayName("프로필 수정 - 프로필 이미지 빈 문자열 허용")
    fun `updateProfile - 프로필 이미지에 빈 문자열을 보내면 기본 이미지로 비운다`() {
        val member = createAndSaveMember(
            memberId = "emptyimg",
            nickname = "빈이미지",
            email = "emptyimg@example.com",
            socialId = "emptyimg",
            profileImage = "https://example.com/old-image.jpg"
        )
        val request = UpdateProfileRequest(
            nickname = null,
            profileImage = ""
        )

        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(200)
            .body("data.nickname", equalTo("빈이미지"))
            .body("data.profileImage", equalTo(""))
    }

    @Test
    @DisplayName("프로필 수정 - 현재 닉네임 그대로와 새 이미지 URL")
    fun `updateProfile - 현재 닉네임을 그대로 보내면 중복 검사 없이 닉네임을 유지하고 이미지 URL만 바꾼다`() {
        val member = createAndSaveMember(nickname = "그대로닉", profileImage = "https://example.com/old-image.jpg")
        val request = UpdateProfileRequest(nickname = "그대로닉", profileImage = "https://example.com/new-image.jpg")

        jsonRequest(member.id, request)
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(200)
            .body("data.nickname", equalTo("그대로닉"))
            .body("data.profileImage", equalTo("https://example.com/new-image.jpg"))

        val saved = reloaded(member)
        assertThat(saved.nickname).isEqualTo("그대로닉")
        assertThat(saved.profileImage).isEqualTo("https://example.com/new-image.jpg")
    }

    @Test
    @DisplayName("프로필 수정 - 허용 외 문자가 있는 닉네임")
    fun `updateProfile - 닉네임에 허용 외 문자가 있으면 MB102로 거부하고 회원 행을 바꾸지 않는다`() {
        val member = createAndSaveMember(nickname = "원래닉네임", profileImage = "https://example.com/old-image.jpg")
        val request = UpdateProfileRequest(nickname = "닉네임!", profileImage = "https://example.com/new-image.jpg")

        jsonRequest(member.id, request)
            .`when`()
            .patch("/api/v1/members/me")
            .then()
            .statusCode(400)
            .body("code", equalTo(MemberErrorCode.MEMBER_NICKNAME_INVALID_FORMAT.code))

        val saved = reloaded(member)
        assertThat(saved.nickname).isEqualTo("원래닉네임")
        assertThat(saved.profileImage).isEqualTo("https://example.com/old-image.jpg")
    }

    @Test
    @DisplayName("비밀번호 변경 - 정상 케이스")
    fun `changePassword - 정상적으로 비밀번호를 변경한다`() {
        val other = createMemberWithPassword(memberId = "pwdother", email = "pwdother@example.com")
        val member = createMemberWithPassword(
            memberId = "pwdtester1",
            nickname = "비밀번호테스터",
            email = "member4@example.com",
            password = "oldPassword123!"
        )
        val authHeader = getBearerToken(member.id)
        val request = ChangePasswordRequest(
            currentPassword = "oldPassword123!",
            newPassword = "newPassword123!"
        )

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .put("/api/v1/members/password")
            .then()
            .statusCode(200)
            .body("message", equalTo("비밀번호가 변경되었습니다"))
        assertPasswordChanged(member, other, from = "oldPassword123!", to = "newPassword123!")
    }

    @Test
    @DisplayName("비밀번호 변경 - 인증되지 않은 사용자")
    fun `changePassword - 인증되지 않은 사용자는 비밀번호를 변경할 수 없다`() {
        val request = ChangePasswordRequest(
            currentPassword = "oldPassword123!",
            newPassword = "newPassword123!"
        )

        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .put("/api/v1/members/password")
            .then()
            .statusCode(401)
    }

    @Test
    @DisplayName("비밀번호 변경 - 현재 비밀번호 불일치")
    fun `changePassword - 현재 비밀번호가 일치하지 않으면 변경할 수 없다`() {
        val member = createMemberWithPassword(
            memberId = "pwdtester2",
            nickname = "비밀번호테스터2",
            email = "member5@example.com",
            password = "oldPassword123!"
        )
        val authHeader = getBearerToken(member.id)
        val request = ChangePasswordRequest(
            currentPassword = "wrongPassword123!",
            newPassword = "newPassword123!"
        )

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .put("/api/v1/members/password")
            .then()
            .statusCode(400)
            .body("code", equalTo(MemberErrorCode.INVALID_CURRENT_PASSWORD.code))
        assertMemberUnchanged(member)
    }

    @Test
    @DisplayName("비밀번호 변경 - 비밀번호가 없는 소셜 회원")
    fun `changePassword - 비밀번호가 없는 소셜 회원은 유효한 요청이어도 MB103으로 거부한다`() {
        val member = createAndSaveMember(provider = SocialProvider.GOOGLE)
        val request = ChangePasswordRequest(currentPassword = "anyPassword123!", newPassword = "newPassword123!")

        jsonRequest(member.id, request)
            .`when`()
            .put("/api/v1/members/password")
            .then()
            .statusCode(400)
            .body("code", equalTo(MemberErrorCode.INVALID_CURRENT_PASSWORD.code))

        assertThat(reloaded(member).password).isNull()
    }

    @Test
    @DisplayName("비밀번호 변경 - 새 비밀번호 규칙 위반")
    fun `changePassword - 새 비밀번호가 규칙에 맞지 않으면 C101로 거부하고 비밀번호를 바꾸지 않는다`() {
        val member = createMemberWithPassword(password = "oldPassword123!")
        val request = ChangePasswordRequest(currentPassword = "oldPassword123!", newPassword = "abc")

        jsonRequest(member.id, request)
            .`when`()
            .put("/api/v1/members/password")
            .then()
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))

        assertThat(passwordEncoder.matches("oldPassword123!", reloaded(member).password)).isTrue()
    }

    private fun createMemberWithoutProfile(
        email: String = "noprofile@example.com"
    ): MemberJpaEntity {
        val member = MemberJpaEntity(
            memberId = null,
            nickname = null,
            email = email,
            socialId = email,
            provider = SocialProvider.GOOGLE,
            role = null,
            profileImage = ""
        )
        return memberJpaRepository.save(member)
    }

    @Test
    @DisplayName("프로필 설정 - 정상 케이스")
    fun `setupProfile - 정상적으로 프로필을 설정한다`() {
        val other = saveOtherMember()
        val member = createMemberWithoutProfile(email = "setup1@example.com")
        val authHeader = getBearerToken(member.id)
        val request = SetupProfileRequest(
            memberId = "newuser1",
            nickname = "새닉네임"
        )

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/members/setup-profile")
            .then()
            .statusCode(200)
            .body("message", equalTo("프로필 설정이 완료되었습니다"))
            .body("data.memberId", equalTo("newuser1"))
            .body("data.nickname", equalTo("새닉네임"))
            .assertStoredMemberId(member, other, memberId = "newuser1", nickname = "새닉네임")
    }

    @Test
    @DisplayName("프로필 설정 - 대표 칭호가 있는 회원의 응답 role")
    fun `setupProfile - 대표 칭호가 있는 회원이 설정하면 응답 role에 그 회원의 대표 칭호를 담는다`() {
        saveOtherMember(role = saveRole("다른 칭호"))
        val role = saveRole("대표 칭호")
        val member = createAndSaveEmailMember(email = "rolesetup@example.com", password = "encoded", role = role)

        jsonRequest(member.id, SetupProfileRequest(memberId = "rolesetup", nickname = "칭호설정"))
            .`when`()
            .post("/api/v1/members/setup-profile")
            .then()
            .statusCode(200)
            .body("data.memberId", equalTo("rolesetup"))
            .body("data.provider", equalTo("EMAIL"))
            .hasRole(role)
    }

    @Test
    @DisplayName("프로필 설정 - 인증되지 않은 사용자")
    fun `setupProfile - 인증되지 않은 사용자는 프로필을 설정할 수 없다`() {
        val request = SetupProfileRequest(
            memberId = "newuser2",
            nickname = "새닉네임"
        )

        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/members/setup-profile")
            .then()
            .statusCode(401)
    }

    @Test
    @DisplayName("프로필 설정 - 아이디 중복")
    fun `setupProfile - 이미 사용 중인 아이디로 설정할 수 없다`() {
        createAndSaveMember(
            memberId = "takenid",
            nickname = "기존유저",
            email = "existing@example.com",
            socialId = "existing123"
        )
        val member = createMemberWithoutProfile(email = "setup2@example.com")
        val authHeader = getBearerToken(member.id)
        val request = SetupProfileRequest(
            memberId = "takenid",
            nickname = "새닉네임2"
        )

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/members/setup-profile")
            .then()
            .statusCode(409)
            .body("code", equalTo(MemberErrorCode.MEMBER_ID_ALREADY_EXISTS.code))
        assertMemberUnchanged(member)
    }

    @Test
    @DisplayName("프로필 설정 - 설정을 마친 회원이 자기 현재 아이디로 다시 설정")
    fun `setupProfile - 프로필 설정을 마친 회원이 자기 현재 아이디를 보내면 본인을 빼지 않아 MB302로 거부한다`() {
        val member = createAndSaveMember(memberId = "doneuser", nickname = "설정완료")
        val request = SetupProfileRequest(memberId = "doneuser", nickname = "새닉네임")

        jsonRequest(member.id, request)
            .`when`()
            .post("/api/v1/members/setup-profile")
            .then()
            .statusCode(409)
            .body("code", equalTo(MemberErrorCode.MEMBER_ID_ALREADY_EXISTS.code))

        assertThat(reloaded(member).nickname).isEqualTo("설정완료")
    }

    @Test
    @DisplayName("프로필 설정 - 아이디 형식 오류")
    fun `setupProfile - 아이디에 영문과 숫자 외 문자가 있으면 C101로 거부한다`() {
        val member = createMemberWithoutProfile(email = "badid@example.com")
        val request = SetupProfileRequest(memberId = "bad-id!", nickname = "새닉네임")

        jsonRequest(member.id, request)
            .`when`()
            .post("/api/v1/members/setup-profile")
            .then()
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))

        val saved = reloaded(member)
        assertThat(saved.memberId).isNull()
        assertThat(saved.nickname).isNull()
    }

    @Test
    @DisplayName("프로필 설정 - 다른 회원 아이디의 대소문자 변형")
    fun `setupProfile - 다른 회원 아이디와 대소문자만 다른 아이디는 MB302로 거부한다`() {
        saveOtherMember(memberId = "takenid")
        val member = createMemberWithoutProfile(email = "casesetup@example.com")
        val request = SetupProfileRequest(memberId = "TakenId", nickname = "새닉네임")

        jsonRequest(member.id, request)
            .`when`()
            .post("/api/v1/members/setup-profile")
            .then()
            .statusCode(409)
            .body("code", equalTo(MemberErrorCode.MEMBER_ID_ALREADY_EXISTS.code))

        assertThat(reloaded(member).memberId).isNull()
    }

    @Test
    @DisplayName("아이디 중복 확인 - 사용 가능")
    fun `checkMemberId - 사용 가능한 아이디를 확인한다`() {
        val request = CheckMemberIdRequest(memberId = "availableid")

        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/members/check-id")
            .then()
            .statusCode(200)
            .body("message", equalTo("아이디 중복 확인 완료"))
            .body("data.memberId", equalTo("availableid"))
            .body("data.available", equalTo(true))
    }

    @Test
    @DisplayName("아이디 중복 확인 - 이미 사용 중")
    fun `checkMemberId - 이미 사용 중인 아이디를 확인한다`() {
        createAndSaveMember(
            memberId = "takenid2",
            nickname = "사용중유저",
            email = "taken@example.com"
        )
        val request = CheckMemberIdRequest(memberId = "takenid2")

        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/members/check-id")
            .then()
            .statusCode(200)
            .body("message", equalTo("아이디 중복 확인 완료"))
            .body("data.memberId", equalTo("takenid2"))
            .body("data.available", equalTo(false))
    }

    @Test
    @DisplayName("아이디 중복 확인 - 사용 중인 아이디의 대소문자 변형")
    fun `checkMemberId - 사용 중인 아이디와 대소문자만 다른 아이디도 사용할 수 없다고 응답한다`() {
        saveOtherMember(memberId = "takenid2")

        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(CheckMemberIdRequest(memberId = "TAKENID2"))
            .`when`()
            .post("/api/v1/members/check-id")
            .then()
            .statusCode(200)
            .body("message", equalTo("아이디 중복 확인 완료"))
            .body("data.memberId", equalTo("TAKENID2"))
            .body("data.available", equalTo(false))
    }

    @Test
    @DisplayName("아이디 변경 - 정상 케이스")
    fun `changeMemberId - 정상적으로 아이디를 변경한다`() {
        val other = saveOtherMember()
        val member = createAndSaveMember(
            memberId = "olduserid",
            nickname = "아이디변경유저",
            email = "changeid@example.com",
            socialId = "changeid123"
        )
        val authHeader = getBearerToken(member.id)
        val request = ChangeMemberIdRequest(memberId = "newuserid")

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .patch("/api/v1/members/me/member-id")
            .then()
            .statusCode(200)
            .body("message", equalTo("아이디가 변경되었습니다"))
            .body("data.memberId", equalTo("newuserid"))
            .assertStoredMemberId(member, other, memberId = "newuserid", nickname = "아이디변경유저")
    }

    @Test
    @DisplayName("아이디 변경 - 대표 칭호가 있는 회원의 응답 role")
    fun `changeMemberId - 대표 칭호가 있는 회원이 변경하면 응답 role에 그 회원의 대표 칭호를 담는다`() {
        saveOtherMember(role = saveRole("다른 칭호"))
        val role = saveRole("대표 칭호")
        val member = createAndSaveMember(nickname = "칭호회원", role = role)

        jsonRequest(member.id, ChangeMemberIdRequest(memberId = "rolechanged"))
            .`when`()
            .patch("/api/v1/members/me/member-id")
            .then()
            .statusCode(200)
            .body("data.memberId", equalTo("rolechanged"))
            .hasRole(role)
    }

    @Test
    @DisplayName("아이디 변경 - 인증되지 않은 사용자")
    fun `changeMemberId - 인증되지 않은 사용자는 아이디를 변경할 수 없다`() {
        val request = ChangeMemberIdRequest(memberId = "newuserid")

        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .patch("/api/v1/members/me/member-id")
            .then()
            .statusCode(401)
    }

    @Test
    @DisplayName("아이디 변경 - 아이디 중복")
    fun `changeMemberId - 이미 사용 중인 아이디로 변경할 수 없다`() {
        createAndSaveMember(
            memberId = "takenchangeid",
            nickname = "기존유저",
            email = "existingchange@example.com",
            socialId = "existingchange123"
        )
        val member = createAndSaveMember(
            memberId = "mychangeid",
            nickname = "변경시도유저",
            email = "mychange@example.com",
            socialId = "mychange123"
        )
        val authHeader = getBearerToken(member.id)
        val request = ChangeMemberIdRequest(memberId = "takenchangeid")

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .patch("/api/v1/members/me/member-id")
            .then()
            .statusCode(409)
            .body("code", equalTo(MemberErrorCode.MEMBER_ID_ALREADY_EXISTS.code))
        assertMemberUnchanged(member)
    }

    @Test
    @DisplayName("아이디 변경 - 대소문자만 변경")
    fun `changeMemberId - 자신의 아이디를 대소문자만 바꿔 변경할 수 있다`() {
        val member = createAndSaveMember(
            memberId = "caseuser",
            nickname = "케이스유저",
            email = "caseuser@example.com",
            socialId = "caseuser123"
        )
        val authHeader = getBearerToken(member.id)
        val request = ChangeMemberIdRequest(memberId = "CaseUser")

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .patch("/api/v1/members/me/member-id")
            .then()
            .statusCode(200)
            .body("data.memberId", equalTo("CaseUser"))
    }

    @Test
    @DisplayName("아이디 변경 - 현재와 동일한 아이디")
    fun `changeMemberId - 현재와 동일한 아이디로 요청해도 성공한다`() {
        val member = createAndSaveMember(
            memberId = "sameuserid",
            nickname = "동일유저",
            email = "sameuser@example.com",
            socialId = "sameuser123"
        )

        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .contentType(ContentType.JSON)
            .body(ChangeMemberIdRequest(memberId = "sameuserid"))
            .`when`()
            .patch("/api/v1/members/me/member-id")
            .then()
            .statusCode(200)
            .body("data.memberId", equalTo("sameuserid"))
    }

    @Test
    @DisplayName("아이디 변경 - 타 회원 아이디의 대소문자 변형")
    fun `changeMemberId - 다른 회원 아이디의 대소문자 변형으로는 변경할 수 없다`() {
        createAndSaveMember(
            memberId = "otheruser",
            nickname = "다른유저",
            email = "otheruser@example.com",
            socialId = "otheruser123"
        )
        val member = createAndSaveMember(
            memberId = "myuserid",
            nickname = "내유저",
            email = "myuser@example.com",
            socialId = "myuser123"
        )

        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .contentType(ContentType.JSON)
            .body(ChangeMemberIdRequest(memberId = "OtherUser"))
            .`when`()
            .patch("/api/v1/members/me/member-id")
            .then()
            .statusCode(409)
            .body("code", equalTo(MemberErrorCode.MEMBER_ID_ALREADY_EXISTS.code))
    }

    @Test
    @DisplayName("회원 탈퇴 - 정상 케이스")
    fun `withdraw - 정상적으로 회원을 탈퇴한다`() {
        val member = createAndSaveMember(
            nickname = "탈퇴유저",
            email = "withdraw@example.com"
        )
        val authHeader = getBearerToken(member.id)

        RestAssured.given()
            .header("Authorization", authHeader)
            .`when`()
            .delete("/api/v1/members/me")
            .then()
            .statusCode(204)
    }

    @Test
    @DisplayName("회원 탈퇴 - 인증되지 않은 사용자")
    fun `withdraw - 인증되지 않은 사용자는 탈퇴할 수 없다`() {
        RestAssured.given()
            .`when`()
            .delete("/api/v1/members/me")
            .then()
            .statusCode(401)
    }

    private fun reloaded(member: MemberJpaEntity): MemberJpaEntity = memberJpaRepository.findById(member.id).get()

    private fun saveOtherMember(memberId: String = OTHER_MEMBER_ID, role: RoleJpaEntity? = null): MemberJpaEntity {
        return createAndSaveMember(
            memberId = memberId,
            nickname = OTHER_NICKNAME,
            email = "other@example.com",
            socialId = "other123",
            role = role
        )
    }

    private fun saveRole(name: String): RoleJpaEntity =
        roleJpaRepository.save(RoleJpaEntity(name = name, description = "$name 설명"))

    private fun jsonRequest(memberPk: Long, body: Any): RequestSpecification =
        RestAssured.given()
            .header("Authorization", getBearerToken(memberPk))
            .contentType(ContentType.JSON)
            .body(body)

    private fun multipartRequest(memberPk: Long, vararg parts: MultiPartSpecification): RequestSpecification =
        parts.fold(
            RestAssured.given()
                .header("Authorization", getBearerToken(memberPk))
                .contentType(ContentType.MULTIPART)
        ) { spec, part -> spec.multiPart(part) }

    private fun requestPart(json: String, mimeType: String = "application/json"): MultiPartSpecification =
        MultiPartSpecBuilder(json)
            .controlName("request")
            .mimeType(mimeType)
            .charset("UTF-8")
            .build()

    private fun ValidatableResponse.hasRole(role: RoleJpaEntity): ValidatableResponse =
        body("data.role.id", equalTo(role.id!!.toInt()))
            .body("data.role.name", equalTo(role.name))
            .body("data.role.description", equalTo(role.description))

    private fun ValidatableResponse.hasAccountFields(
        role: RoleJpaEntity?,
        provider: String,
        emailVerified: Boolean
    ): ValidatableResponse {
        val withRole = if (role == null) body("data.role", nullValue()) else hasRole(role)
        return withRole
            .body("data.provider", equalTo(provider))
            .body("data.emailVerified", equalTo(emailVerified))
    }

    private fun ValidatableResponse.assertStoredProfile(
        member: MemberJpaEntity,
        untouched: MemberJpaEntity,
        nickname: String,
        profileImage: String
    ) {
        body("data.profileImage", equalTo(profileImage))
            .hasAccountFields(role = null, provider = "GOOGLE", emailVerified = false)
        val saved = reloaded(member)
        assertThat(saved.nickname).isEqualTo(nickname)
        assertThat(saved.profileImage).isEqualTo(profileImage)
        assertMemberUnchanged(untouched)
    }

    private fun ValidatableResponse.assertStoredMemberId(
        member: MemberJpaEntity,
        untouched: MemberJpaEntity,
        memberId: String,
        nickname: String
    ) {
        body("data.nickname", equalTo(nickname))
            .hasAccountFields(role = null, provider = "GOOGLE", emailVerified = false)
        val saved = reloaded(member)
        assertThat(saved.memberId).isEqualTo(memberId)
        assertThat(saved.nickname).isEqualTo(nickname)
        assertMemberUnchanged(untouched)
    }

    private fun assertPasswordChanged(member: MemberJpaEntity, untouched: MemberJpaEntity, from: String, to: String) {
        val savedPassword = reloaded(member).password
        assertThat(passwordEncoder.matches(to, savedPassword)).isTrue()
        assertThat(passwordEncoder.matches(from, savedPassword)).isFalse()
        assertMemberUnchanged(untouched)
    }

    private fun assertMemberUnchanged(member: MemberJpaEntity) {
        assertThat(reloaded(member).updatableFields()).isEqualTo(member.updatableFields())
    }

    private fun MemberJpaEntity.updatableFields(): List<Any?> =
        listOf(memberId, nickname, profileImage, password, emailVerified)
}
