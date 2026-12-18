package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.feed.adapter.input.web.dto.UpdateFeedRequestDto
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedTagJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedTagJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.util.Jackson2Mappers
import com.example.mykku.util.MultipartParts
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.path.json.JsonPath
import io.restassured.response.ValidatableResponse
import io.restassured.specification.MultiPartSpecification
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matcher
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.sql.ResultSet
import java.time.LocalDateTime

@DisplayName("피드 수정 API 통합 테스트")
class FeedUpdateControllerTest : BaseControllerTest() {

    private val objectMapper = Jackson2Mappers.PLAIN

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedTagJpaRepository: FeedTagJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @ParameterizedTest(name = "{displayName} [tags={0}]")
    @MethodSource("tagUpdates")
    @DisplayName("피드 수정 - tags가 null이면 기존 태그를 두고, 배열이면 작성과 같은 규칙으로 정리해 통째로 바꾼다")
    fun `updateFeed - tags가 null이면 유지하고 배열이면 정규화해 교체한다`(tags: List<String>?, expected: List<String>) {
        val author = createAndSaveMember()
        val feed = saveFeed(author, tags = listOf("기존1", "기존2"))

        patchFeed(author.id, feed.id!!, updateRequest(title = "새 제목", tags = tags))
            .statusCode(200)
            .body("data.tags.title", responseTagTitlesMatcher(tags, expected))

        assertThat(tagTitles(feed.id!!)).isEqualTo(expected)
    }

    @Test
    @DisplayName("피드 수정 - 자기 이미지 삭제와 새 이미지 추가가 함께 반영된다")
    fun `updateFeed - 자기 이미지 삭제와 새 이미지 추가가 함께 반영된다`() {
        val author = createAndSaveMember()
        val feed = saveFeed(author)
        val ids = saveImages(feed, "a.jpg", "b.jpg")
        val keptUrl = imageUrls(feed.id!!)[1]

        val json = patchFeed(author.id, feed.id!!, updateRequest(deleteImageIds = listOf(ids[0])), images = 2)
            .statusCode(200)
            .extract().jsonPath()

        val expectedUrls = listOf(keptUrl) + testImageUploadService.uploadedUrls
        assertThat(json.getList<String>("data.images.url")).hasSize(3).isEqualTo(expectedUrls)
        assertThat(imageUrls(feed.id!!)).isEqualTo(expectedUrls)
        assertThat(imageIds(feed.id!!)).doesNotContain(ids[0])
    }

    @Test
    @DisplayName("피드 수정 - PATCH 응답 data는 같은 토큰으로 조회한 상세 data와 updatedAt만 빼고 같다")
    fun `updateFeed - PATCH 응답은 updatedAt만 빼고 상세 조회와 같다`() {
        val author = createAndSaveMember(role = roleJpaRepository.save(RoleJpaEntity(name = "칭호", description = "설명")))
        val feed = saveFeedWithDistinctIds(author, tags = listOf("기존"))
        val ids = saveImages(feed, "a.jpg", "b.jpg")
        saveLikesCommentAndContestTag(feed.id!!, author.id, contestTag = "y")
        val request = updateRequest("새 제목", "새 내용", listOf(" x ", "y"), listOf(ids[0]))

        val patched = patchFeed(author.id, feed.id!!, request, images = 1)
            .statusCode(200)
            .body("data.likeCount", equalTo(2), "data.isLiked", equalTo(true), "data.commentCount", equalTo(1))
            .body("data.tags.isContest", equalTo(listOf(false, true)))
            .extract().jsonPath()
        val fetched = getFeed(author.id, feed.id!!).statusCode(200).extract().jsonPath()

        assertThat(patched.getMap<String, Any>("data").minus("updatedAt"))
            .isEqualTo(fetched.getMap<String, Any>("data").minus("updatedAt"))
    }

    @Test
    @DisplayName("피드 수정 - 현재 동작: 제목을 바꾼 PATCH 응답의 updatedAt은 수정 전 값이고 상세 조회의 updatedAt은 수정 뒤 DB 값이다")
    fun `updateFeed - 현재 동작 제목을 바꾼 PATCH 응답의 updatedAt은 수정 전 값이다`() {
        val author = createAndSaveMember()
        val feedId = saveFeedWithStoredTimes(author)

        patchFeed(author.id, feedId, updateRequest(title = "새 제목"))
            .statusCode(200)
            .body("data.title", equalTo("새 제목"), "data.updatedAt", equalTo(STORED_UPDATED_AT_JSON))
        val fetched = getFeed(author.id, feedId)
            .statusCode(200)
            .body("data.title", equalTo("새 제목"), "data.createdAt", equalTo(STORED_CREATED_AT_JSON))
            .extract().jsonPath()

        assertThat(LocalDateTime.parse(fetched.getString("data.updatedAt")))
            .isEqualTo(updatedAtColumn(feedId))
            .isNotEqualTo(STORED_UPDATED_AT)
    }

    @Test
    @DisplayName("피드 수정 - 현재 동작: 태그만 바꾼 PATCH는 feed 행을 UPDATE하지 않아 응답·상세 조회·DB의 updatedAt이 수정 전 값 그대로다")
    fun `updateFeed - 현재 동작 태그만 바꾼 PATCH는 updatedAt이 바뀌지 않는다`() {
        val author = createAndSaveMember()
        val feedId = saveFeedWithStoredTimes(author)

        patchFeed(author.id, feedId, updateRequest(tags = listOf("새태그")))
            .statusCode(200)
            .body("data.tags.title", contains("새태그"), "data.updatedAt", equalTo(STORED_UPDATED_AT_JSON))
        getFeed(author.id, feedId)
            .statusCode(200)
            .body("data.tags.title", contains("새태그"), "data.updatedAt", equalTo(STORED_UPDATED_AT_JSON))

        assertThat(updatedAtColumn(feedId)).isEqualTo(STORED_UPDATED_AT)
    }

    @Test
    @DisplayName("피드 수정 - 작성자가 아닌 회원은 403 FD201이고 제목·내용·태그·이미지 행이 그대로이며 업로드하지 않는다")
    fun `updateFeed - 다른 회원은 403 FD201이고 아무것도 바뀌지 않는다`() {
        val feed = saveFeed(createAndSaveMember(), tags = listOf("기존"))
        val ids = saveImages(feed, "a.jpg")
        val before = snapshot(feed.id!!)

        patchFeed(otherMember().id, feed.id!!, changeAllRequest(ids), images = 1)
            .statusCode(403)
            .body("code", equalTo(FeedErrorCode.FEED_FORBIDDEN_ACCESS.code))

        assertThat(snapshot(feed.id!!)).isEqualTo(before)
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("피드 수정 - 작성자가 탈퇴한(member_id NULL) 피드는 어느 회원이 보내도 403 FD201이고 행이 그대로다")
    fun `updateFeed - 탈퇴한 작성자의 피드는 403 FD201`() {
        val feed = saveFeed(null, tags = listOf("기존"))
        val ids = saveImages(feed, "a.jpg")
        val before = snapshot(feed.id!!)

        patchFeed(createAndSaveMember().id, feed.id!!, changeAllRequest(ids), images = 1)
            .statusCode(403)
            .body("code", equalTo(FeedErrorCode.FEED_FORBIDDEN_ACCESS.code))

        assertThat(snapshot(feed.id!!)).isEqualTo(before)
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("피드 수정 - 없는 피드는 404 FD001이고 업로드하지 않는다")
    fun `updateFeed - 없는 피드는 404 FD001`() {
        val member = createAndSaveMember()

        patchFeed(member.id, NON_EXISTENT_FEED_ID, changeAllRequest(emptyList()), images = 1)
            .statusCode(404)
            .body("code", equalTo(FeedErrorCode.FEED_NOT_FOUND.code))

        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("피드 수정 - 토큰이 없으면 유효한 request·images 파트를 보내도 401 AU201이고 행이 그대로다")
    fun `updateFeed - 토큰이 없으면 401 AU201`() {
        val feed = saveFeed(createAndSaveMember(), tags = listOf("기존"))
        val ids = saveImages(feed, "a.jpg")
        val before = snapshot(feed.id!!)

        multipart(changeAllRequest(ids), images = 1).`when`().patch(PATH, feed.id).then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))

        assertThat(snapshot(feed.id!!)).isEqualTo(before)
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("피드 수정 - deleteImageIds에 다른 피드의 이미지 ID를 섞으면 400 FD103이고 두 피드의 이미지 행이 그대로다")
    fun `updateFeed - 다른 피드의 이미지 ID를 섞으면 400 FD103`() {
        val author = createAndSaveMember()
        val feed = saveFeed(author)
        val ids = saveImages(feed, "a.jpg", "b.jpg")
        val otherFeed = saveFeed(otherMember())
        val otherIds = saveImages(otherFeed, "c.jpg")

        patchFeed(author.id, feed.id!!, updateRequest(deleteImageIds = listOf(ids[0], otherIds[0])))
            .statusCode(400)
            .body("code", equalTo(FeedErrorCode.FEED_IMAGE_NOT_FOUND.code))

        assertThat(imageIds(feed.id!!)).isEqualTo(ids)
        assertThat(imageIds(otherFeed.id!!)).isEqualTo(otherIds)
    }

    @Test
    @DisplayName("피드 수정 - deleteImageIds에 같은 ID가 두 번 있으면 400 FD103이고 이미지 행이 그대로다")
    fun `updateFeed - 중복 이미지 ID는 400 FD103`() {
        val author = createAndSaveMember()
        val feed = saveFeed(author)
        val ids = saveImages(feed, "a.jpg", "b.jpg")

        patchFeed(author.id, feed.id!!, updateRequest(deleteImageIds = listOf(ids[0], ids[0])))
            .statusCode(400)
            .body("code", equalTo(FeedErrorCode.FEED_IMAGE_NOT_FOUND.code))

        assertThat(imageIds(feed.id!!)).isEqualTo(ids)
    }

    @Test
    @DisplayName("피드 수정 - 기존 10장에 새 이미지 1장을 더하면 400 FD102이고 업로드 없이 이미지 행이 그대로다")
    fun `updateFeed - 최종 이미지가 11장이면 400 FD102`() {
        val author = createAndSaveMember()
        val feed = saveFeed(author)
        val ids = saveImages(feed, *TEN_IMAGES)

        patchFeed(author.id, feed.id!!, updateRequest(title = "새 제목"), images = 1)
            .statusCode(400)
            .body("code", equalTo(FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED.code))

        assertThat(imageIds(feed.id!!)).isEqualTo(ids)
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("피드 수정 - 10장 중 1장 삭제와 1장 추가는 200이고 응답 images 10개가 DB 이미지 행(id 오름차순)과 같다")
    fun `updateFeed - 10장에서 1장 삭제와 1장 추가는 200`() {
        val author = createAndSaveMember()
        val feed = saveFeed(author)
        val ids = saveImages(feed, *TEN_IMAGES)

        val json = patchFeed(author.id, feed.id!!, updateRequest(deleteImageIds = listOf(ids[3])), images = 1)
            .statusCode(200)
            .body("data.images.size()", equalTo(10))
            .extract().jsonPath()

        assertThat(responseImages(json)).isEqualTo(imageRows(feed.id!!))
        assertThat(imageIds(feed.id!!)).doesNotContain(ids[3]).containsAll(ids - ids[3])
        assertThat(imageUrls(feed.id!!).last()).isEqualTo(testImageUploadService.uploadedUrls.single())
    }

    @Test
    @DisplayName("피드 수정 - 최종 이미지 수 검사가 삭제 ID 검사보다 먼저라 남의 이미지 ID를 섞고 10장을 넘기면 400 FD102다")
    fun `updateFeed - 남의 이미지 ID를 섞고 10장을 넘기면 FD102가 먼저다`() {
        val author = createAndSaveMember()
        val feed = saveFeed(author)
        val ids = saveImages(feed, *TEN_IMAGES)
        val otherIds = saveImages(saveFeed(otherMember()), "c.jpg")

        patchFeed(author.id, feed.id!!, updateRequest(deleteImageIds = otherIds), images = 2)
            .statusCode(400)
            .body("code", equalTo(FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED.code))

        assertThat(imageIds(feed.id!!)).isEqualTo(ids)
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    private fun patchFeed(memberPk: Long, feedId: Long, request: UpdateFeedRequestDto, images: Int = 0) =
        multipart(request, images).headers(createAuthHeaders(memberPk)).`when`().patch(PATH, feedId).then()

    private fun multipart(request: UpdateFeedRequestDto, images: Int): RequestSpecification {
        val spec = RestAssured.given()
            .contentType(ContentType.MULTIPART)
            .multiPart(jsonPart(request))
        repeat(images) { spec.multiPart(MultipartParts.image("images")) }
        return spec
    }

    private fun jsonPart(request: UpdateFeedRequestDto): MultiPartSpecification =
        MultiPartSpecBuilder(objectMapper.writeValueAsString(request))
            .controlName("request")
            .mimeType("application/json")
            .charset(Charsets.UTF_8)
            .build()

    private fun getFeed(memberPk: Long, feedId: Long): ValidatableResponse =
        RestAssured.given().headers(createAuthHeaders(memberPk)).`when`().get(PATH, feedId).then()

    private fun responseTagTitlesMatcher(tags: List<String>?, expected: List<String>): Matcher<*> =
        if (tags == null) containsInAnyOrder(*expected.toTypedArray()) else equalTo(expected)

    private fun saveFeedWithDistinctIds(author: MemberJpaEntity, tags: List<String>): FeedJpaEntity {
        val other = otherMember()
        jdbcTemplate.update(INSERT_LIKE, other.id, saveFeed(other).id)
        createAndSaveBoard(title = "빈 게시판")
        return saveFeed(author, tags)
    }

    private fun saveFeedWithStoredTimes(author: MemberJpaEntity): Long {
        val feedId = saveFeed(author).id!!
        jdbcTemplate.update(UPDATE_FEED_TIMES, STORED_CREATED_AT, STORED_UPDATED_AT, feedId)
        return feedId
    }

    private fun updatedAtColumn(feedId: Long): LocalDateTime =
        jdbcTemplate.queryForObject(SELECT_UPDATED_AT, LocalDateTime::class.java, feedId)!!

    private fun saveLikesCommentAndContestTag(feedId: Long, authorPk: Long, contestTag: String) {
        val likerPk = createAndSaveMember(memberId = "liker", email = "liker@example.com", socialId = "liker").id
        listOf(authorPk, likerPk).forEach { jdbcTemplate.update(INSERT_LIKE, it, feedId) }
        jdbcTemplate.update(INSERT_COMMENT, feedId, likerPk)
        jdbcTemplate.update(INSERT_CONTEST)
        jdbcTemplate.update(INSERT_CONTEST_TAG, contestTag)
    }

    private fun updateRequest(
        title: String? = null,
        content: String? = null,
        tags: List<String>? = null,
        deleteImageIds: List<Long>? = null
    ) = UpdateFeedRequestDto(title, content, boardId = null, tags = tags, deleteImageIds = deleteImageIds)

    private fun changeAllRequest(deleteImageIds: List<Long>) =
        updateRequest("바뀐 제목", "바뀐 내용", listOf("새태그"), deleteImageIds)

    private fun otherMember(): MemberJpaEntity =
        createAndSaveMember(memberId = "othermember", email = "other@example.com", socialId = "other")

    private fun saveFeed(member: MemberJpaEntity?, tags: List<String> = emptyList()): FeedJpaEntity {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "원래 제목", content = "원래 내용", member = member, board = createAndSaveBoard())
        )
        tags.forEach { feedTagJpaRepository.save(FeedTagJpaEntity(feed = feed, title = it)) }
        return feed
    }

    private fun saveImages(feed: FeedJpaEntity, vararg names: String): List<Long> {
        createAndSaveFeedImages(feed, *names)
        return imageIds(feed.id!!)
    }

    private fun snapshot(feedId: Long): List<Any> = listOf(
        jdbcTemplate.queryForMap("SELECT title, content, updated_at FROM feed WHERE id = ?", feedId),
        tagTitles(feedId),
        imageIds(feedId)
    )

    private fun tagTitles(feedId: Long): List<String> =
        jdbcTemplate.queryForList(SELECT_TAG_TITLES, String::class.java, feedId).requireNoNulls()

    private fun imageIds(feedId: Long): List<Long> =
        jdbcTemplate.queryForList(SELECT_IMAGE_IDS, Long::class.java, feedId).requireNoNulls()

    private fun imageUrls(feedId: Long): List<String> =
        jdbcTemplate.queryForList(SELECT_IMAGE_URLS, String::class.java, feedId).requireNoNulls()

    private fun imageRows(feedId: Long): List<List<Any>> =
        jdbcTemplate.query(SELECT_IMAGE_ROWS, RowMapper { rs, _ -> imageRow(rs) }, feedId)

    private fun imageRow(rs: ResultSet): List<Any> =
        listOf(rs.getLong("id"), rs.getString("url"), rs.getInt("width"), rs.getInt("height"))

    private fun responseImages(json: JsonPath): List<List<Any>> =
        json.getList<Map<String, Any>>("data.images").map(::responseImage)

    private fun responseImage(image: Map<String, Any>): List<Any> =
        listOf((image["id"] as Number).toLong(), image["url"]!!, image["width"]!!, image["height"]!!)

    companion object {
        private const val PATH = "/api/v1/feeds/{feedId}"
        private const val NON_EXISTENT_FEED_ID = 99999L
        private const val SELECT_TAG_TITLES = "SELECT title FROM feed_tag WHERE feed_id = ? ORDER BY id"
        private const val INSERT_LIKE =
            "INSERT INTO like_feed (member_id, feed_id, created_at, updated_at) VALUES (?, ?, NOW(6), NOW(6))"
        private const val INSERT_COMMENT =
            "INSERT INTO feed_comment (content, feed_id, member_id, created_at, updated_at) " +
                "VALUES ('댓글', ?, ?, NOW(6), NOW(6))"
        private const val INSERT_CONTEST =
            "INSERT INTO contest (title, started_at, expired_at, status, thumbnail_url, created_at, updated_at) " +
                "VALUES ('콘테스트', NOW(6), NOW(6), 'ACTIVE', 'https://example.com/thumbnail.jpg', NOW(6), NOW(6))"
        private const val INSERT_CONTEST_TAG =
            "INSERT INTO contest_tag (title, contest_id, created_at, updated_at) " +
                "SELECT ?, MAX(id), NOW(6), NOW(6) FROM contest"
        private const val SELECT_IMAGE_IDS = "SELECT id FROM feed_image WHERE feed_id = ? ORDER BY id"
        private const val SELECT_IMAGE_URLS = "SELECT url FROM feed_image WHERE feed_id = ? ORDER BY id"
        private const val SELECT_IMAGE_ROWS =
            "SELECT id, url, width, height FROM feed_image WHERE feed_id = ? ORDER BY id"
        private const val UPDATE_FEED_TIMES = "UPDATE feed SET created_at = ?, updated_at = ? WHERE id = ?"
        private const val SELECT_UPDATED_AT = "SELECT updated_at FROM feed WHERE id = ?"
        private const val STORED_CREATED_AT_JSON = "2001-02-01T10:00:00.34"
        private const val STORED_UPDATED_AT_JSON = "2001-03-01T11:00:00.12"
        private val STORED_CREATED_AT: LocalDateTime = LocalDateTime.of(2001, 2, 1, 10, 0, 0, 340_000_000)
        private val STORED_UPDATED_AT: LocalDateTime = LocalDateTime.of(2001, 3, 1, 11, 0, 0, 120_000_000)
        private val TEN_IMAGES = Array(10) { "image-$it.jpg" }
        private val SEVEN_TAGS = (1..7).map { "태그$it" }

        @JvmStatic
        fun tagUpdates(): List<Arguments> = listOf(
            Arguments.of(null, listOf("기존1", "기존2")),
            Arguments.of(emptyList<String>(), emptyList<String>()),
            Arguments.of(listOf(" x ", "x", "", "y"), listOf("x", "y")),
            Arguments.of(listOf(" y ", "x", "y"), listOf("y", "x")),
            Arguments.of(SEVEN_TAGS, SEVEN_TAGS)
        )
    }
}
