package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.util.MultipartParts.image
import com.example.mykku.util.MultipartParts.text
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import io.restassured.specification.MultiPartSpecification
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("어드민 콘테스트·하루덕담 수정 API 음성 케이스 통합 테스트")
class AdminApiNegativeUpdateTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("콘테스트 수정 - 관리자 세션이 없으면 유효한 본문과 썸네일을 보내도 401 AD202이고 썸네일을 올리지 않고 콘테스트도 그대로다")
    fun `콘테스트 수정 - 미인증이면 401 AD202`() {
        val contest = saveContest()

        putContest(RestAssured.given(), contest.id!!, validContestParts() + image("thumbnailImage"))
            .statusCode(401)
            .body("code", equalTo(AdminErrorCode.UNAUTHORIZED.code))

        val saved = contestJpaRepository.findById(contest.id!!).get()
        assertThat(listOf(saved.title, saved.thumbnailUrl)).containsExactly(CONTEST_TITLE, THUMBNAIL_URL)
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("하루덕담 수정 - 관리자 세션이 없으면 유효한 본문이어도 401 AD202이고 제목·내용·날짜는 그대로다")
    fun `하루덕담 수정 - 미인증이면 401 AD202`() {
        val message = saveMessage()

        putMessage(RestAssured.given(), message.id!!, messageBody(title = "새 제목", content = "새 내용"))
            .statusCode(401)
            .body("code", equalTo(AdminErrorCode.UNAUTHORIZED.code))

        assertMessageUnchanged(message)
    }

    @Test
    @DisplayName("하루덕담 수정 - 내용이 43자이거나 제목이 빈 문자열이면 400 C101이고 제목·내용·날짜는 그대로다")
    fun `하루덕담 수정 - 내용 43자와 빈 제목은 C101`() {
        val message = saveMessage()

        putMessage(admin(), message.id!!, messageBody(title = "새 제목", content = "가".repeat(43)))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
        putMessage(admin(), message.id!!, messageBody(title = "", content = "새 내용"))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))

        assertMessageUnchanged(message)
    }

    private fun admin(): RequestSpecification {
        return RestAssured.given().sessionId(adminSessionId)
    }

    private fun putContest(
        spec: RequestSpecification,
        contestId: Long,
        parts: List<MultiPartSpecification>
    ): ValidatableResponse {
        var request = spec.contentType("multipart/form-data")
        parts.forEach { request = request.multiPart(it) }
        return request.`when`().put("/admin/api/v1/contests/{contestId}", contestId).then()
    }

    private fun validContestParts(): List<MultiPartSpecification> {
        return listOf(
            text("title", "새 콘테스트"),
            text("startedAt", "2026-01-02T00:00:00"),
            text("expiredAt", "2026-01-30T00:00:00"),
            text("tags", "덕질"),
            text("_keepImageUrls", "on")
        )
    }

    private fun putMessage(spec: RequestSpecification, id: Long, body: Map<String, String>): ValidatableResponse {
        return spec.contentType(ContentType.JSON)
            .body(body)
            .`when`()
            .put("/admin/api/v1/dailymessages/{id}", id)
            .then()
    }

    private fun messageBody(title: String, content: String): Map<String, String> {
        return mapOf("title" to title, "content" to content, "date" to "2026-02-01")
    }

    private fun saveContest(): ContestJpaEntity {
        return contestJpaRepository.save(
            ContestJpaEntity(
                title = CONTEST_TITLE,
                startedAt = LocalDateTime.of(2026, 1, 1, 0, 0),
                expiredAt = LocalDateTime.of(2026, 1, 31, 0, 0),
                thumbnailUrl = THUMBNAIL_URL
            )
        )
    }

    private fun saveMessage(): DailyMessageJpaEntity {
        return dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = MESSAGE_TITLE, content = MESSAGE_CONTENT, date = MESSAGE_DATE)
        )
    }

    private fun assertMessageUnchanged(message: DailyMessageJpaEntity) {
        val saved = dailyMessageJpaRepository.findById(message.id!!).get()
        assertThat(Triple(saved.title, saved.content, saved.date))
            .isEqualTo(Triple(MESSAGE_TITLE, MESSAGE_CONTENT, MESSAGE_DATE))
    }

    companion object {
        private const val CONTEST_TITLE = "콘테스트"
        private const val THUMBNAIL_URL = "https://test-bucket.s3.amazonaws.com/contest-images/old-thumbnail.jpg"
        private const val MESSAGE_TITLE = "제목"
        private const val MESSAGE_CONTENT = "내용"
        private val MESSAGE_DATE: LocalDate = LocalDate.of(2026, 1, 1)
    }
}
