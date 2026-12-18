package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.feed.adapter.input.web.dto.CreateFeedRequestDto
import com.example.mykku.feed.adapter.input.web.dto.UpdateFeedRequestDto
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedTagJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedTagJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.image.exception.ImageErrorCode
import com.example.mykku.image.exception.ImageException
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.Jackson2Mappers
import com.example.mykku.util.MultipartParts
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.MultiPartSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import software.amazon.awssdk.core.exception.SdkClientException

@DisplayName("피드 작성·수정 - 이미지를 올린 뒤 실패한 요청의 응답·행과 에러 코드 우선순위 (BUG-22)")
class FeedImageCompensationControllerTest : BaseControllerTest() {

    private val objectMapper = Jackson2Mappers.PLAIN

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedTagJpaRepository: FeedTagJpaRepository

    @ParameterizedTest(name = "{displayName} [{1}]")
    @MethodSource("invalidTags")
    @DisplayName("피드 작성 - 이미지 2장을 올린 뒤 태그가 규칙을 어기면 응답은 400 그 코드 그대로이고 피드·태그·이미지 행이 없다")
    fun `피드 작성 업로드 뒤 태그 오류 응답`(tag: String, errorCode: FeedErrorCode) {
        val member = createAndSaveMember()

        val response = postFeed(member.id, createRequest(createAndSaveBoard().id!!, tag), images = 2)

        assertErrorBody(response, errorCode)
        assertThat(testImageUploadService.uploadedUrls).hasSize(2)
        assertThat(listOf("feed", "feed_tag", "feed_image").map(::countRows)).containsOnly(0)
    }

    @ParameterizedTest(name = "{displayName} [{1}]")
    @MethodSource("invalidTags")
    @DisplayName("피드 수정 - 새 이미지 1장을 올린 뒤 태그가 규칙을 어기면 응답은 400 그 코드 그대로이고 제목·태그·이미지 행이 그대로다")
    fun `피드 수정 업로드 뒤 태그 오류 응답`(tag: String, errorCode: FeedErrorCode) {
        val member = createAndSaveMember()
        val feedId = saveFeed(member)
        val before = rowsOf(feedId)

        val response = patchFeed(member.id, feedId, updateRequest(tag), images = 1)

        assertErrorBody(response, errorCode)
        assertThat(testImageUploadService.uploadedUrls).hasSize(1)
        assertThat(rowsOf(feedId)).isEqualTo(before)
    }

    @Test
    @DisplayName("피드 작성 - 이미지 업로드가 S3 오류로 실패하면 500 C402 그대로이고 피드 행이 없다")
    fun `피드 작성 업로드 S3 오류 응답`() {
        val member = createAndSaveMember()
        testImageUploadService.failUploads(SdkClientException.create("S3 업로드 실패"))

        val response = postFeed(member.id, createRequest(createAndSaveBoard().id!!, "정상"), images = 1)

        assertErrorBody(response, CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
        assertThat(listOf("feed", "feed_tag", "feed_image").map(::countRows)).containsOnly(0)
    }

    @Test
    @DisplayName("피드 작성 - 이미지와 태그가 함께 틀리면 업로드가 먼저라 이미지 오류(IM103)가 태그 오류(FD107)보다 먼저 나온다")
    fun `피드 작성 이미지와 태그 함께 오류 우선순위`() {
        val member = createAndSaveMember()
        testImageUploadService.failUploads(ImageException.imageInvalidFormat())

        val response = postFeed(member.id, createRequest(createAndSaveBoard().id!!, "ㅋㅋ"), images = 1)

        assertErrorBody(response, ImageErrorCode.IMAGE_INVALID_FORMAT)
        assertThat(listOf("feed", "feed_tag", "feed_image").map(::countRows)).containsOnly(0)
    }

    @Test
    @DisplayName("피드 수정 - 이미지와 태그가 함께 틀리면 업로드가 먼저라 이미지 오류(IM103)가 태그 오류(FD107)보다 먼저 나온다")
    fun `피드 수정 이미지와 태그 함께 오류 우선순위`() {
        val member = createAndSaveMember()
        val feedId = saveFeed(member)
        val before = rowsOf(feedId)
        testImageUploadService.failUploads(ImageException.imageInvalidFormat())

        val response = patchFeed(member.id, feedId, updateRequest("ㅋㅋ"), images = 1)

        assertErrorBody(response, ImageErrorCode.IMAGE_INVALID_FORMAT)
        assertThat(rowsOf(feedId)).isEqualTo(before)
    }

    @ParameterizedTest(name = "{displayName} [{1}]")
    @MethodSource("invalidTags")
    @DisplayName("피드 작성 - 이미지 2장을 올린 뒤 태그 오류로 롤백되면 이 요청이 올린 2장을 한 번에 지운다")
    fun `피드 작성 롤백이면 올린 이미지 보상 삭제`(tag: String, errorCode: FeedErrorCode) {
        val member = createAndSaveMember()

        postFeed(member.id, createRequest(createAndSaveBoard().id!!, tag), images = 2)

        assertThat(testImageUploadService.deleteAllCalls.map { it.urls })
            .containsExactly(testImageUploadService.uploadedUrls)
        assertThat(testImageUploadService.uploadedUrls).hasSize(2)
    }

    @ParameterizedTest(name = "{displayName} [{1}]")
    @MethodSource("invalidTags")
    @DisplayName("피드 수정 - 새 이미지를 올린 뒤 태그 오류로 롤백되면 이 요청이 올린 이미지만 지우고 기존 이미지 URL은 지우지 않는다")
    fun `피드 수정 롤백이면 새 이미지만 보상 삭제`(tag: String, errorCode: FeedErrorCode) {
        val member = createAndSaveMember()
        val feedId = saveFeed(member)

        patchFeed(member.id, feedId, updateRequest(tag), images = 1)

        assertThat(testImageUploadService.deletedUrls).containsExactlyElementsOf(testImageUploadService.uploadedUrls)
        assertThat(testImageUploadService.deletedUrls).doesNotContainAnyElementsOf(imageUrlsOf(feedId))
    }

    @Test
    @DisplayName("피드 작성·수정 - 커밋되면 올린 이미지를 지우지 않는다")
    fun `커밋되면 보상 삭제 없음`() {
        val member = createAndSaveMember()
        val feedId = saveFeed(member)

        postFeed(member.id, createRequest(createAndSaveBoard().id!!, "태그"), images = 1).then().statusCode(200)
        patchFeed(member.id, feedId, updateRequest("태그"), images = 1).then().statusCode(200)

        assertThat(testImageUploadService.uploadedUrls).hasSize(2)
        assertThat(awaitDeletedImageUrls()).isEmpty()
    }

    @Test
    @DisplayName("피드 작성 - 업로드가 S3 오류로 실패하면 올린 것이 없어 지우지 않는다")
    fun `업로드 실패면 보상 삭제 없음`() {
        val member = createAndSaveMember()
        testImageUploadService.failUploads(SdkClientException.create("S3 업로드 실패"))

        postFeed(member.id, createRequest(createAndSaveBoard().id!!, "정상"), images = 1)

        assertThat(testImageUploadService.deleteAllCalls).isEmpty()
    }

    private fun saveFeed(member: MemberJpaEntity): Long {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = ORIGINAL_TITLE, content = "원래 내용", board = createAndSaveBoard(), member = member)
        )
        feedTagJpaRepository.save(FeedTagJpaEntity(feed = feed, title = ORIGINAL_TAG))
        createAndSaveFeedImages(feed, "kept.jpg")
        return feed.id!!
    }

    private fun postFeed(memberPk: Long, request: CreateFeedRequestDto, images: Int): Response =
        multipart(memberPk, jsonPart(request), images).post("/api/v1/feeds")

    private fun patchFeed(memberPk: Long, feedId: Long, request: UpdateFeedRequestDto, images: Int): Response =
        multipart(memberPk, jsonPart(request), images).patch("/api/v1/feeds/{feedId}", feedId)

    private fun multipart(memberPk: Long, request: MultiPartSpecification, images: Int) =
        RestAssured.given()
            .headers(createAuthHeaders(memberPk))
            .contentType(ContentType.MULTIPART)
            .multiPart(request)
            .also { spec -> repeat(images) { spec.multiPart(MultipartParts.image("images")) } }

    private fun jsonPart(request: Any) =
        MultiPartSpecBuilder(objectMapper.writeValueAsString(request))
            .controlName("request")
            .mimeType(MediaType.APPLICATION_JSON_VALUE)
            .charset(Charsets.UTF_8)
            .build()

    private fun createRequest(boardId: Long, tag: String) =
        CreateFeedRequestDto(title = "새 피드", content = "새 피드 본문", boardId = boardId, tags = listOf("정상", tag))

    private fun updateRequest(tag: String) = UpdateFeedRequestDto("바뀐 제목", null, null, listOf("정상", tag), null)

    private fun assertErrorBody(response: Response, errorCode: DomainErrorCode) {
        val expected = """{"code":"${errorCode.code}","message":"${errorCode.message}"}"""
        assertThat(response.statusCode).isEqualTo(errorCode.status.value())
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), Charsets.UTF_8)).isEqualTo(expected)
    }

    private fun rowsOf(feedId: Long): List<Any> = listOf(
        jdbcTemplate.queryForObject("SELECT title FROM feed WHERE id = ?", String::class.java, feedId)!!,
        jdbcTemplate.queryForList(SELECT_TAG_TITLES, String::class.java, feedId),
        jdbcTemplate.queryForList(SELECT_IMAGE_URLS, String::class.java, feedId)
    )

    private fun imageUrlsOf(feedId: Long): List<String> =
        jdbcTemplate.queryForList(SELECT_IMAGE_URLS, String::class.java, feedId).requireNoNulls()

    private fun countRows(table: String): Int =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM $table", Int::class.java)!!

    companion object {
        private const val ORIGINAL_TITLE = "원래 제목"
        private const val ORIGINAL_TAG = "원래"
        private const val SELECT_TAG_TITLES = "SELECT title FROM feed_tag WHERE feed_id = ? ORDER BY id"
        private const val SELECT_IMAGE_URLS = "SELECT url FROM feed_image WHERE feed_id = ? ORDER BY id"

        @JvmStatic
        fun invalidTags(): List<Arguments> = listOf(
            Arguments.of("ㅋㅋ", FeedErrorCode.TAG_INVALID_FORMAT),
            Arguments.of("a".repeat(21), FeedErrorCode.TAG_TITLE_TOO_LONG)
        )
    }
}
