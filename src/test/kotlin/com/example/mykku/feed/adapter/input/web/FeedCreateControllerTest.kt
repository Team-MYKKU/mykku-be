package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.feed.adapter.input.web.dto.CreateFeedRequestDto
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.util.MultipartParts
import com.fasterxml.jackson.databind.ObjectMapper
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.path.json.JsonPath
import io.restassured.response.ValidatableResponse
import io.restassured.specification.MultiPartSpecification
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("피드 작성 API 통합 테스트")
class FeedCreateControllerTest : BaseControllerTest() {

    private val objectMapper = ObjectMapper()

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("피드 작성 - 태그는 trim·빈 값 제외·중복 제거 뒤 입력 순서로, 이미지 2장은 업로드 결과로 저장된다")
    fun `createFeed - 태그를 정규화하고 이미지 2장을 저장한다`() {
        val member = createAndSaveMember()
        val request = request(createAndSaveBoard().id!!, listOf(" a ", "a", "", "b"))

        val json = postFeed(member.id, request, images = 2)
            .statusCode(200)
            .body("message", equalTo("피드가 성공적으로 작성되었습니다."))
            .body("data.tags", contains("a", "b"))
            .body("data.authorId", equalTo(member.memberId))
            .extract().jsonPath()

        assertThat(testImageUploadService.uploadedUrls).hasSize(2)
        assertImagesMatchUploads(json)
        assertThat(tagTitles(json.getLong("data.id"))).containsExactly("a", "b")
    }

    @Test
    @DisplayName("피드 작성 - 태그는 정렬하지 않고 정규화 뒤 처음 나온 순서대로 응답·저장된다")
    fun `createFeed - 태그는 정렬하지 않고 처음 나온 순서를 지킨다`() {
        val member = createAndSaveMember()
        val request = request(createAndSaveBoard().id!!, listOf("b", " a ", "", "b"))

        val feedId = postFeed(member.id, request)
            .statusCode(200)
            .body("data.tags", contains("b", "a"))
            .extract().jsonPath().getLong("data.id")

        assertThat(tagTitles(feedId)).containsExactly("b", "a")
    }

    @Test
    @DisplayName("피드 작성 - 이미지 10장은 저장된다")
    fun `createFeed - 이미지 10장은 저장된다`() {
        val member = createAndSaveMember()

        val json = postFeed(member.id, request(createAndSaveBoard().id!!, listOf("a")), images = 10)
            .statusCode(200)
            .extract().jsonPath()

        assertThat(testImageUploadService.uploadedUrls).hasSize(10)
        assertImagesMatchUploads(json)
    }

    @Test
    @DisplayName("피드 작성 - 없는 boardId는 404 BO001이고 피드 행이 생기지 않는다")
    fun `createFeed - 없는 게시판은 404 BO001`() {
        val member = createAndSaveMember()

        postFeed(member.id, request(NON_EXISTENT_BOARD_ID, listOf("a")))
            .statusCode(404)
            .body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))

        assertThat(countRows("feed")).isZero()
    }

    @Test
    @DisplayName("피드 작성 - 이미지 11장은 컨트롤러에서 400 FD102로 막혀 업로드와 피드 행이 없다")
    fun `createFeed - 이미지 11장은 업로드 전에 400 FD102`() {
        val member = createAndSaveMember()

        postFeed(member.id, request(createAndSaveBoard().id!!, listOf("a")), images = 11)
            .statusCode(400)
            .body("code", equalTo(FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED.code))

        assertThat(testImageUploadService.uploadedUrls).isEmpty()
        assertThat(countRows("feed")).isZero()
    }

    @ParameterizedTest(name = "{displayName} [{1}]")
    @MethodSource("invalidTags")
    @DisplayName("피드 작성 - 규칙을 어긴 태그는 400이고 롤백되어 피드·태그·이미지 행이 없다")
    fun `createFeed - 규칙을 어긴 태그는 400이고 롤백된다`(tag: String, errorCode: FeedErrorCode) {
        val member = createAndSaveMember()

        postFeed(member.id, request(createAndSaveBoard().id!!, listOf("정상", tag)), images = 1)
            .statusCode(400)
            .body("code", equalTo(errorCode.code))

        assertThat(listOf("feed", "feed_tag", "feed_image").map(::countRows)).containsOnly(0)
    }

    private fun assertImagesMatchUploads(json: JsonPath) {
        val feedId = json.getLong("data.id")
        assertThat(json.getList<String>("data.images.url")).isEqualTo(testImageUploadService.uploadedUrls)
        assertThat(json.getList<Int>("data.images.width")).containsOnly(800)
        assertThat(json.getList<Int>("data.images.height")).containsOnly(600)
        assertThat(json.getList<Number>("data.images.id").map { it.toLong() }).isEqualTo(imageIds(feedId))
        assertThat(imageUrls(feedId)).isEqualTo(testImageUploadService.uploadedUrls)
    }

    private fun postFeed(memberPk: Long, request: CreateFeedRequestDto, images: Int = 0): ValidatableResponse {
        val spec = RestAssured.given()
            .headers(createAuthHeaders(memberPk))
            .contentType(ContentType.MULTIPART)
            .multiPart(jsonPart(request))
        repeat(images) { spec.multiPart(MultipartParts.image("images")) }
        return spec.`when`().post("/api/v1/feeds").then()
    }

    private fun jsonPart(request: CreateFeedRequestDto): MultiPartSpecification =
        MultiPartSpecBuilder(objectMapper.writeValueAsString(request))
            .controlName("request")
            .mimeType("application/json")
            .charset(Charsets.UTF_8)
            .build()

    private fun request(boardId: Long, tags: List<String>): CreateFeedRequestDto =
        CreateFeedRequestDto(title = "새 피드", content = "새 피드 본문", boardId = boardId, tags = tags)

    private fun countRows(table: String): Int =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM $table", Int::class.java)!!

    private fun tagTitles(feedId: Long): List<String> =
        jdbcTemplate.queryForList(SELECT_TAG_TITLES, String::class.java, feedId)

    private fun imageIds(feedId: Long): List<Long> =
        jdbcTemplate.queryForList(SELECT_IMAGE_IDS, Long::class.java, feedId)

    private fun imageUrls(feedId: Long): List<String> =
        jdbcTemplate.queryForList(SELECT_IMAGE_URLS, String::class.java, feedId)

    companion object {
        private const val NON_EXISTENT_BOARD_ID = 99999L
        private const val SELECT_TAG_TITLES = "SELECT title FROM feed_tag WHERE feed_id = ? ORDER BY id"
        private const val SELECT_IMAGE_IDS = "SELECT id FROM feed_image WHERE feed_id = ? ORDER BY id"
        private const val SELECT_IMAGE_URLS = "SELECT url FROM feed_image WHERE feed_id = ? ORDER BY id"

        @JvmStatic
        fun invalidTags(): List<Arguments> = listOf(
            Arguments.of("ㅋㅋ", FeedErrorCode.TAG_INVALID_FORMAT),
            Arguments.of("a".repeat(21), FeedErrorCode.TAG_TITLE_TOO_LONG)
        )
    }
}
