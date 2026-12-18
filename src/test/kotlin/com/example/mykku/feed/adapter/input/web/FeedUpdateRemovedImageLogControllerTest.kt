package com.example.mykku.feed.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.feed.adapter.input.web.dto.UpdateFeedRequestDto
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.application.usecase.UpdateFeedUseCaseImpl
import com.example.mykku.util.Jackson2Mappers
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("피드 수정 - deleteImageIds로 빠진 이미지는 지금처럼 S3에서 지우지 않고 이미 읽은 URL을 INFO로만 남긴다 (OPS-08)")
class FeedUpdateRemovedImageLogControllerTest : BaseControllerTest() {

    private val objectMapper = Jackson2Mappers.PLAIN

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    fun `빠진 이미지의 피드 id와 URL을 INFO 한 줄로 남기고 응답·남은 이미지는 그대로이며 S3 삭제는 없다`() {
        val member = createAndSaveMember()
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "제목", content = "내용", board = createAndSaveBoard(), member = member)
        )
        val (removed, kept) = createAndSaveFeedImages(feed, "removed.jpg", "kept.jpg")

        val infos = LogCapture(UpdateFeedUseCaseImpl::class.java).use { logs ->
            patchDeletingImage(member.id, feed.id!!, imageIdOf(removed)).then().statusCode(200)
            logs.messages(Level.INFO)
        }

        assertThat(infos).containsExactly("피드 수정으로 빠진 이미지 1개는 S3에서 지우지 않습니다: feedId=${feed.id}, urls=[$removed]")
        assertThat(jdbcTemplate.queryForList(SELECT_URLS, String::class.java, feed.id)).containsExactly(kept)
        assertThat(awaitDeletedImageUrls()).isEmpty()
    }

    @Test
    fun `deleteImageIds가 없으면 빠진 이미지 로그를 남기지 않는다`() {
        val member = createAndSaveMember()
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "제목", content = "내용", board = createAndSaveBoard(), member = member)
        )

        val infos = LogCapture(UpdateFeedUseCaseImpl::class.java).use { logs ->
            patch(member.id, feed.id!!, UpdateFeedRequestDto("바뀐 제목", null, null, null, null)).then().statusCode(200)
            logs.messages(Level.INFO)
        }

        assertThat(infos).isEmpty()
    }

    @Test
    fun `같은 요청이 뒤에서 태그 오류로 롤백되면 빠진 이미지 로그를 남기지 않고 이미지 행이 그대로다`() {
        val member = createAndSaveMember()
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "제목", content = "내용", board = createAndSaveBoard(), member = member)
        )
        val (removed) = createAndSaveFeedImages(feed, "removed.jpg")

        val infos = LogCapture(UpdateFeedUseCaseImpl::class.java).use { logs ->
            val request = UpdateFeedRequestDto(null, null, null, listOf("ㅋㅋ"), listOf(imageIdOf(removed)))
            patch(member.id, feed.id!!, request).then().statusCode(400)
            logs.messages(Level.INFO)
        }

        assertThat(infos).isEmpty()
        assertThat(jdbcTemplate.queryForList(SELECT_URLS, String::class.java, feed.id)).containsExactly(removed)
    }

    private fun patchDeletingImage(memberPk: Long, feedId: Long, imageId: Long) =
        patch(memberPk, feedId, UpdateFeedRequestDto(null, null, null, null, listOf(imageId)))

    private fun patch(memberPk: Long, feedId: Long, request: UpdateFeedRequestDto) =
        RestAssured.given()
            .headers(createAuthHeaders(memberPk))
            .contentType(ContentType.MULTIPART)
            .multiPart(
                MultiPartSpecBuilder(objectMapper.writeValueAsString(request)).controlName("request")
                    .mimeType(MediaType.APPLICATION_JSON_VALUE).charset(Charsets.UTF_8).build()
            )
            .patch("/api/v1/feeds/{feedId}", feedId)

    private fun imageIdOf(url: String): Long =
        jdbcTemplate.queryForObject("SELECT id FROM feed_image WHERE url = ?", Long::class.java, url)!!

    private companion object {
        const val SELECT_URLS = "SELECT url FROM feed_image WHERE feed_id = ? ORDER BY id"
    }
}
