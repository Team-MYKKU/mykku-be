package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedTagJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedTagJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.image.exception.ImageErrorCode
import com.example.mykku.image.exception.ImageException
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.Jackson2Mappers
import com.example.mykku.util.MultipartParts
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("피드 작성·수정 - tags 배열의 null 원소는 태그 정규화 지점에서 400 C101이고 앞선 검사가 먼저다 (BUG-19)")
class FeedTagNullElementControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedTagJpaRepository: FeedTagJpaRepository

    @Test
    @DisplayName("피드 작성 - 이미지 2장과 null 원소 tags를 보내면 400 C101 바이트이고 피드·태그·이미지 행이 없으며 올린 2장을 지운다")
    fun `피드 작성 null 원소 tags는 C101`() {
        val member = createAndSaveMember()

        val response = postFeed(member.id, createRequest(createAndSaveBoard().id!!), images = 2)

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_INPUT)
        assertThat(listOf("feed", "feed_tag", "feed_image").map(::countRows)).containsOnly(0)
        assertThat(testImageUploadService.deleteAllCalls.map { it.urls })
            .containsExactly(testImageUploadService.uploadedUrls)
        assertThat(testImageUploadService.uploadedUrls).hasSize(2)
    }

    @Test
    @DisplayName("피드 수정 - 새 이미지 1장과 null 원소 tags를 보내면 400 C101 바이트이고 제목·태그·이미지 행이 그대로며 새 이미지만 지운다")
    fun `피드 수정 null 원소 tags는 C101`() {
        val member = createAndSaveMember()
        val feedId = saveFeed(member)
        val before = rowsOf(feedId)

        val response = patchFeed(member.id, feedId, images = 1)

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_INPUT)
        assertThat(rowsOf(feedId)).isEqualTo(before)
        assertThat(testImageUploadService.deletedUrls).containsExactlyElementsOf(testImageUploadService.uploadedUrls)
        assertThat(testImageUploadService.uploadedUrls).hasSize(1)
    }

    @Test
    @DisplayName("피드 작성 - 없는 게시판이면 게시판 검사가 태그 정규화보다 먼저라 null 원소 tags여도 404 BO001이다")
    fun `피드 작성 없는 게시판이 null 원소보다 먼저`() {
        val member = createAndSaveMember()

        val response = postFeed(member.id, createRequest(MISSING_BOARD_ID), images = 0)

        ErrorResponseBytes.assertExact(response, BoardErrorCode.BOARD_NOT_FOUND)
    }

    @Test
    @DisplayName("피드 작성 - 이미지 업로드 오류가 태그 정규화보다 먼저라 null 원소 tags여도 이미지 오류(IM103)다")
    fun `피드 작성 이미지 오류가 null 원소보다 먼저`() {
        val member = createAndSaveMember()
        testImageUploadService.failUploads(ImageException.imageInvalidFormat())

        val response = postFeed(member.id, createRequest(createAndSaveBoard().id!!), images = 1)

        ErrorResponseBytes.assertExact(response, ImageErrorCode.IMAGE_INVALID_FORMAT)
    }

    @Test
    @DisplayName("피드 수정 - 작성자 검사가 태그 정규화보다 먼저라 다른 회원의 null 원소 tags 요청은 403 FD201이고 행이 그대로다")
    fun `피드 수정 작성자 검사가 null 원소보다 먼저`() {
        val feedId = saveFeed(createAndSaveMember())
        val other = createAndSaveMember(memberId = "other", email = "other@example.com", socialId = "other-social")
        val before = rowsOf(feedId)

        val response = patchFeed(other.id, feedId, images = 0)

        ErrorResponseBytes.assertExact(response, FeedErrorCode.FEED_FORBIDDEN_ACCESS)
        assertThat(rowsOf(feedId)).isEqualTo(before)
    }

    private fun saveFeed(member: MemberJpaEntity): Long {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = ORIGINAL_TITLE, content = "원래 내용", board = createAndSaveBoard(), member = member)
        )
        feedTagJpaRepository.save(FeedTagJpaEntity(feed = feed, title = ORIGINAL_TAG))
        createAndSaveFeedImages(feed, "kept.jpg")
        return feed.id!!
    }

    private fun createRequest(boardId: Long): Map<String, Any?> =
        mapOf("title" to "새 피드", "content" to "새 피드 본문", "boardId" to boardId, "tags" to NULL_ELEMENT_TAGS)

    private fun postFeed(memberPk: Long, request: Map<String, Any?>, images: Int): Response =
        multipart(memberPk, request, images).post("/api/v1/feeds")

    private fun patchFeed(memberPk: Long, feedId: Long, images: Int): Response =
        multipart(memberPk, mapOf("title" to "바뀐 제목", "tags" to NULL_ELEMENT_TAGS), images)
            .patch("/api/v1/feeds/{feedId}", feedId)

    private fun multipart(memberPk: Long, request: Map<String, Any?>, images: Int) =
        RestAssured.given()
            .headers(createAuthHeaders(memberPk))
            .contentType(ContentType.MULTIPART)
            .multiPart(
                MultiPartSpecBuilder(Jackson2Mappers.PLAIN.writeValueAsString(request))
                    .controlName("request")
                    .mimeType(MediaType.APPLICATION_JSON_VALUE)
                    .charset(Charsets.UTF_8)
                    .build()
            )
            .also { spec -> repeat(images) { spec.multiPart(MultipartParts.image("images")) } }

    private fun rowsOf(feedId: Long): List<Any> = listOf(
        jdbcTemplate.queryForObject("SELECT title FROM feed WHERE id = ?", String::class.java, feedId)!!,
        jdbcTemplate.queryForList(SELECT_TAG_TITLES, String::class.java, feedId),
        jdbcTemplate.queryForList(SELECT_IMAGE_URLS, String::class.java, feedId)
    )

    private fun countRows(table: String): Int =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM $table", Int::class.java)!!

    companion object {
        private const val ORIGINAL_TITLE = "원래 제목"
        private const val ORIGINAL_TAG = "원래"
        private const val MISSING_BOARD_ID = 999_999L
        private const val SELECT_TAG_TITLES = "SELECT title FROM feed_tag WHERE feed_id = ? ORDER BY id"
        private const val SELECT_IMAGE_URLS = "SELECT url FROM feed_image WHERE feed_id = ? ORDER BY id"
        private val NULL_ELEMENT_TAGS = listOf("덕질", null)
    }
}
