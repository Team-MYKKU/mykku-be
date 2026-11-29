package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.util.MultipartParts.image
import com.example.mykku.util.MultipartParts.text
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import io.restassured.specification.MultiPartSpecification
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("어드민 게시판·덕질노트 생성 입력 검증 통합 테스트")
class AdminCreateValidationTest : BaseControllerTest() {

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("게시판 생성 - logo를 보내도 제목이 빈 문자열이거나 17자면 400 C101이고 로고를 올리지 않고 게시판도 만들지 않는다")
    fun `게시판 생성 - 빈 제목과 17자 제목은 C101`() {
        post(BOARDS_PATH, listOf(text("title", ""), image("logo")))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
        post(BOARDS_PATH, listOf(text("title", "가".repeat(17)), image("logo")))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))

        assertThat(boardJpaRepository.count()).isZero()
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("게시판 생성 - 제목이 유효해도 logo 파트가 없으면 400 C101이고 게시판을 만들지 않는다")
    fun `게시판 생성 - logo 누락은 C101`() {
        post(BOARDS_PATH, listOf(text("title", "새 게시판")))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))

        assertThat(boardJpaRepository.count()).isZero()
    }

    @Test
    @DisplayName("덕질노트 생성 - 제작일과 커버를 보내도 제목이 빈 문자열이거나 101자면 400 C101이고 커버를 올리지 않고 덕질노트도 만들지 않는다")
    fun `덕질노트 생성 - 빈 제목과 101자 제목은 C101`() {
        post(FAN_NOTES_PATH, fanNoteParts(""))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
        post(FAN_NOTES_PATH, fanNoteParts("가".repeat(101)))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))

        assertThat(fanNoteJpaRepository.count()).isZero()
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    private fun post(path: String, parts: List<MultiPartSpecification>): ValidatableResponse {
        var spec = RestAssured.given()
            .sessionId(adminSessionId)
            .contentType("multipart/form-data")
        parts.forEach { spec = spec.multiPart(it) }
        return spec.`when`().post(path).then()
    }

    private fun fanNoteParts(title: String): List<MultiPartSpecification> {
        return listOf(text("title", title), text("productionDate", "2025-01-22"), image("coverImage"))
    }

    companion object {
        private const val BOARDS_PATH = "/admin/api/v1/boards"
        private const val FAN_NOTES_PATH = "/admin/api/v1/fannotes"
    }
}
