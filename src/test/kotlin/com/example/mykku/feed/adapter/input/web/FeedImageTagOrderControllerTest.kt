package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import org.hamcrest.Matchers.contains
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("피드 상세·게시판 피드 목록의 images[]·tags[] 피드 안 id 오름차순 통합 테스트")
class FeedImageTagOrderControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("피드 상세 조회 - 저장 순서·URL 순서·태그 이름 순서와 다른 id로 넣은 이미지와 태그는 id 오름차순으로 나온다")
    fun `getFeedDetail - images와 tags는 id 오름차순이다`() {
        val feeds = saveFeeds()

        RestAssured.given()
            .`when`()
            .get("/api/v1/feeds/{feedId}", feeds.first.id)
            .then()
            .statusCode(200)
            .body("data.images.id", contains(110, 230, 340))
            .body("data.images.url", contains(urlOf("zeta"), urlOf("alpha"), urlOf("mid")))
            .body("data.tags.title", contains("gamma", "alpha", "beta"))
    }

    @Test
    @DisplayName("게시판 피드 목록 조회 - 피드마다 images[]·tags[]는 그 피드 것만 id 오름차순으로 나온다")
    fun `getFeedsByBoard - 피드마다 images와 tags는 id 오름차순이다`() {
        val feeds = saveFeeds()

        RestAssured.given()
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds", feeds.first.board.id)
            .then()
            .statusCode(200)
            .body(imagesOf(feeds.first), contains(110, 230, 340))
            .body(tagsOf(feeds.first), contains("gamma", "alpha", "beta"))
            .body(imagesOf(feeds.second), contains(105, 220, 450))
            .body(tagsOf(feeds.second), contains("delta", "omega", "kappa"))
    }

    private fun saveFeeds(): Feeds {
        val member = createAndSaveMember()
        val board = createAndSaveBoard(title = "정렬 게시판")
        val feeds = Feeds(saveFeed(board, member, "첫 피드"), saveFeed(board, member, "둘째 피드"))
        SAVE_ORDER.forEach { row -> insertImageAndTag(if (row.first) feeds.first else feeds.second, row) }
        return feeds
    }

    private fun saveFeed(board: BoardJpaEntity, member: MemberJpaEntity, title: String): FeedJpaEntity =
        feedJpaRepository.save(FeedJpaEntity(title = title, content = "내용", board = board, member = member))

    private fun insertImageAndTag(feed: FeedJpaEntity, row: Row) {
        jdbcTemplate.update(INSERT_IMAGE, row.id, urlOf(row.imageName), feed.id, CREATED_AT, CREATED_AT)
        jdbcTemplate.update(INSERT_TAG, row.id, feed.id, row.tagTitle, CREATED_AT, CREATED_AT)
    }

    private fun imagesOf(feed: FeedJpaEntity): String = "data.feeds.find { it.id == ${feed.id} }.images.id"

    private fun tagsOf(feed: FeedJpaEntity): String = "data.feeds.find { it.id == ${feed.id} }.tags.title"

    private fun urlOf(name: String): String = "https://cdn.example.com/feed-images/$name.jpg"

    private data class Feeds(val first: FeedJpaEntity, val second: FeedJpaEntity)

    private data class Row(val first: Boolean, val id: Long, val imageName: String, val tagTitle: String)

    private companion object {
        const val INSERT_IMAGE = "INSERT INTO feed_image (id, url, width, height, feed_id, created_at, updated_at) " +
            "VALUES (?, ?, 10, 10, ?, ?, ?)"
        const val INSERT_TAG = "INSERT INTO feed_tag (id, feed_id, title, created_at, updated_at) " +
            "VALUES (?, ?, ?, ?, ?)"
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        val SAVE_ORDER = listOf(
            Row(true, 340, "mid", "beta"),
            Row(false, 220, "second-b", "omega"),
            Row(true, 110, "zeta", "gamma"),
            Row(false, 450, "second-c", "kappa"),
            Row(true, 230, "alpha", "alpha"),
            Row(false, 105, "second-a", "delta")
        )
    }
}
