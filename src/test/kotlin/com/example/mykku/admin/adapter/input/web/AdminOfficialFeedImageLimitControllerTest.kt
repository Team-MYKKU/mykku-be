package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.support.OfficialAccountFixture
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.MultipartParts
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.MultiPartSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("어드민 공식 계정 글 작성 - 이미지 수 검사(FD102)는 받은 파트 수로 게시판·업로드보다 먼저 한다 (MAINT-37 기준)")
class AdminOfficialFeedImageLimitControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        OfficialAccountFixture.insert(jdbcTemplate)
    }

    @Test
    @DisplayName("빈 파일 1개를 포함한 11파트는 빈 파일을 거르지 않고 세어 400 FD102이고 업로드와 글 행이 없다")
    fun `빈 파일을 포함한 11파트는 FD102`() {
        val parts = imageParts(10) + MultipartParts.emptyImage("images")

        val response = create(createAndSaveBoard().id!!, parts)

        assertRejectedBeforeUpload(response)
    }

    @Test
    @DisplayName("없는 게시판에 11장을 보내면 404 BO001보다 먼저 400 FD102이고 업로드와 글 행이 없다")
    fun `없는 게시판의 11장은 FD102`() {
        val response = create(MISSING_BOARD_ID, imageParts(11))

        assertRejectedBeforeUpload(response)
    }

    private fun assertRejectedBeforeUpload(response: Response) {
        ErrorResponseBytes.assertExact(response, FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED)
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM feed", Int::class.java)).isZero()
    }

    private fun create(boardId: Long, images: List<MultiPartSpecification>): Response {
        val spec = RestAssured.given().sessionId(adminSessionId).contentType(ContentType.MULTIPART)
            .multiPart(requestPart())
        images.forEach { spec.multiPart(it) }
        return spec.`when`().post("/admin/api/v1/boards/$boardId/feeds")
    }

    private fun imageParts(count: Int): List<MultiPartSpecification> =
        List(count) { MultipartParts.image("images", "image-$it.png") }

    private fun requestPart(): MultiPartSpecification =
        MultiPartSpecBuilder("""{"title":"공지","content":"본문","tags":["공지"]}""")
            .controlName("request")
            .mimeType("application/json")
            .charset(Charsets.UTF_8)
            .build()

    private companion object {
        const val MISSING_BOARD_ID = 99_999L
    }
}
