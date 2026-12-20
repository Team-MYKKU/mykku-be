package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.MultipartParts
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.MultiPartSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("피드 작성 - 이미지 수 검사(FD102)는 받은 파트 수로 프로필·게시판·업로드보다 먼저 한다 (MAINT-37 기준)")
class FeedCreateImageLimitPrecedenceControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("빈 파일 1개를 포함한 11파트는 빈 파일을 거르지 않고 세어 IM101이 아니라 400 FD102이고 업로드와 피드 행이 없다")
    fun `빈 파일을 포함한 11파트는 FD102`() {
        val member = createAndSaveMember()
        val parts = imageParts(10) + MultipartParts.emptyImage("images")

        val response = post(member.id, requestPart(createAndSaveBoard().id!!), parts)

        assertRejectedBeforeUpload(response, FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED)
    }

    @Test
    @DisplayName("프로필을 마치지 않은 회원이 11장을 보내면 403 MB201보다 먼저 400 FD102이고 업로드와 피드 행이 없다")
    fun `프로필 미완성 회원의 11장은 FD102`() {
        val member = createAndSaveMember(memberId = null)

        val response = post(member.id, requestPart(createAndSaveBoard().id!!), imageParts(11))

        assertRejectedBeforeUpload(response, FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED)
    }

    @Test
    @DisplayName("없는 boardId로 11장을 보내면 404 BO001보다 먼저 400 FD102이고 업로드와 피드 행이 없다")
    fun `없는 게시판의 11장은 FD102`() {
        val member = createAndSaveMember()

        val response = post(member.id, requestPart(MISSING_BOARD_ID), imageParts(11))

        assertRejectedBeforeUpload(response, FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED)
    }

    @Test
    @DisplayName("토큰 없이 11장을 보내면 FD102보다 먼저 401 AU201이고 업로드와 피드 행이 없다")
    fun `토큰 없는 11장은 AU201`() {
        val response = post(null, requestPart(createAndSaveBoard().id!!), imageParts(11))

        assertRejectedBeforeUpload(response, AuthErrorCode.UNAUTHORIZED)
    }

    @Test
    @DisplayName("본문이 1001자인 요청으로 11장을 보내면 요청 검증이 먼저라 400 C101(내용 한도 message)이고 업로드와 피드 행이 없다")
    fun `본문 1001자의 11장은 C101`() {
        val member = createAndSaveMember()
        val request = requestPart(createAndSaveBoard().id!!, content = "가".repeat(1001))

        val response = post(member.id, request, imageParts(11))

        assertThat(response.statusCode).isEqualTo(400)
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(CONTENT_TOO_LONG_BODY)
        assertNothingWritten()
    }

    private fun assertRejectedBeforeUpload(response: Response, errorCode: DomainErrorCode) {
        ErrorResponseBytes.assertExact(response, errorCode)
        assertNothingWritten()
    }

    private fun assertNothingWritten() {
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM feed", Int::class.java)).isZero()
    }

    private fun post(memberPk: Long?, request: MultiPartSpecification, images: List<MultiPartSpecification>): Response {
        val spec = RestAssured.given().contentType(ContentType.MULTIPART).multiPart(request)
        memberPk?.let { spec.headers(createAuthHeaders(it)) }
        images.forEach { spec.multiPart(it) }
        return spec.`when`().post("/api/v1/feeds")
    }

    private fun imageParts(count: Int): List<MultiPartSpecification> =
        List(count) { MultipartParts.image("images", "image-$it.png") }

    private fun requestPart(boardId: Long, content: String = "본문"): MultiPartSpecification =
        MultiPartSpecBuilder("""{"title":"제목","content":"$content","boardId":$boardId,"tags":["태그"]}""")
            .controlName("request")
            .mimeType("application/json")
            .charset(UTF_8)
            .build()

    private companion object {
        const val MISSING_BOARD_ID = 99_999L
        val CONTENT_TOO_LONG_BODY =
            """{"code":"${CommonErrorCode.INVALID_INPUT.code}","message":"내용은 1000자 이하여야 합니다"}"""
    }
}
