package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.adapter.input.web.dto.UpdateFeedRequestDto
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedTagJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedTagJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.MultipartParts
import tools.jackson.databind.ObjectMapper
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Connection
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName("피드 수정 경합 - 같은 피드에 겹친 PATCH(이미지+태그)의 지금 응답과 남는 행 (BUG-20 현재 동작)")
class FeedUpdateRaceControllerTest : BaseControllerTest() {

    private val objectMapper = ObjectMapper()

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedTagJpaRepository: FeedTagJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private val author: MemberJpaEntity by lazy { createMember("raceauthor") }

    @BeforeEach
    fun requirePerformanceSchema() {
        val performanceSchema = jdbcTemplate.queryForObject("SELECT @@performance_schema", Int::class.java)
        assertThat(performanceSchema).withFailMessage(PERFORMANCE_SCHEMA_REQUIRED, performanceSchema).isEqualTo(1)
    }

    @Test
    @DisplayName(
        "현재 동작: 이미지 INSERT가 잠금에 멈춘 사이 태그만 바꾼 PATCH가 커밋되면, 멈췄던 PATCH는 옛 스냅샷의 태그를 " +
            "지우다 0행 DELETE로 롤백되어 500 C402이고 앞선 PATCH 결과만 남는다"
    )
    fun `updateFeed - 앞선 태그 교체가 커밋된 뒤 늦은 PATCH의 태그 삭제가 0행이면 500 C402다`() {
        val decoy = saveDecoyFeed()
        val feed = saveFeed(author, ORIGINAL_TAGS, "kept.jpg")
        val (late, early) = raceStaleTagDelete(feed.id)

        assertErrorBody(late, CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(early.statusCode()).isEqualTo(200)
        assertThat(early.path<String>("data.title")).isEqualTo(ORIGINAL_TITLE)
        assertThat(early.path<List<String>>("data.tags.title")).containsExactly(EARLY_TAG)
        assertThat(early.path<List<String>>("data.images.url")).isEqualTo(feed.imageUrls)
        assertThat(rowsOf(feed.id)).isEqualTo(FeedRows(ORIGINAL_TITLE, listOf(EARLY_TAG), feed.imageUrls))
        assertThat(rowsOf(decoy.id)).isEqualTo(decoy.rows)
        assertThat(testImageUploadService.deletedUrls).hasSize(1).isEqualTo(testImageUploadService.uploadedUrls)
    }

    @Test
    @DisplayName(
        "현재 동작: 제목·태그·이미지를 함께 바꾼 PATCH 두 건이 피드 공유 잠금을 쥔 채 태그 INSERT에서 멈췄다 풀리면, " +
            "커밋의 UPDATE feed가 교착해 한쪽은 409 C301이고 다른 쪽은 200이며 이긴 쪽 결과만 남는다"
    )
    fun `updateFeed - 겹친 PATCH 두 건이 커밋 UPDATE에서 교착하면 한쪽은 409 C301이고 다른 쪽은 200이다`() {
        val decoy = saveDecoyFeed()
        val feed = saveFeed(author, ORIGINAL_TAGS, "kept.jpg")
        val responses = raceDeadlock(feed.id)

        assertThat(responses.map { it.statusCode() }).containsExactlyInAnyOrder(200, 409)
        assertErrorBody(responses.single { it.statusCode() == 409 }, CommonErrorCode.RESOURCE_LOCK_CONFLICT)
        val winner = responses.single { it.statusCode() == 200 }
        val winnerTitle = winner.path<String>("data.title")
        assertThat(winnerTitle).isIn(DEADLOCK_REQUESTS.map { it.title })
        assertThat(winner.path<List<String>>("data.tags.title")).containsExactly(tagOf(winnerTitle))
        val winnerUrls = winner.path<List<String>>("data.images.url")
        assertThat(winnerUrls).hasSize(2).startsWith(feed.imageUrls.single())
        assertThat(rowsOf(feed.id)).isEqualTo(FeedRows(winnerTitle, listOf(tagOf(winnerTitle)), winnerUrls))
        assertThat(rowsOf(decoy.id)).isEqualTo(decoy.rows)
        assertOnlyLoserUploadDeleted(winnerUrls)
    }

    private fun assertOnlyLoserUploadDeleted(winnerUrls: List<String>) {
        val loserUploads = testImageUploadService.uploadedUrls - winnerUrls.toSet()
        assertThat(testImageUploadService.uploadedUrls).hasSize(RACERS)
        assertThat(testImageUploadService.deletedUrls).hasSize(1).isEqualTo(loserUploads)
    }

    private fun raceStaleTagDelete(feedId: Long): Pair<ExtractableResponse<Response>, ExtractableResponse<Response>> {
        fillConnectionPool(POOL_CONNECTIONS)
        val executor = Executors.newFixedThreadPool(RACERS)
        try {
            dataSource.connection.use { lockHolder ->
                lockFeedRange(lockHolder, FEED_IMAGE_TABLE, feedId)
                val late = submitPatch(executor, feedId, LATE_REQUEST)
                awaitWaitingLocks(FEED_IMAGE_TABLE, 1)
                val early = submitPatch(executor, feedId, EARLY_REQUEST, images = 0)
                val earlyResponse = early.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                lockHolder.commit()
                return late.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to earlyResponse
            }
        } finally {
            executor.shutdownNow()
        }
    }

    private fun raceDeadlock(feedId: Long): List<ExtractableResponse<Response>> {
        fillConnectionPool(POOL_CONNECTIONS)
        val executor = Executors.newFixedThreadPool(RACERS)
        try {
            dataSource.connection.use { lockHolder ->
                lockFeedRange(lockHolder, FEED_TAG_TABLE, feedId)
                val futures = DEADLOCK_REQUESTS.map { submitPatch(executor, feedId, it) }
                awaitWaitingLocks(FEED_TAG_TABLE, RACERS)
                lockHolder.commit()
                return futures.map { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
            }
        } finally {
            executor.shutdownNow()
        }
    }

    private fun lockFeedRange(connection: Connection, table: String, feedId: Long) {
        connection.autoCommit = false
        connection.prepareStatement("SELECT id FROM $table WHERE feed_id = ? FOR UPDATE").use { statement ->
            statement.setLong(1, feedId)
            statement.executeQuery().close()
        }
    }

    private fun awaitWaitingLocks(table: String, count: Int) {
        await().atMost(Duration.ofSeconds(TIMEOUT_SECONDS)).until { waitingLockCount(table) >= count }
    }

    private fun waitingLockCount(table: String): Int =
        jdbcTemplate.queryForObject(WAITING_LOCKS_QUERY, Int::class.java, table) ?: 0

    private fun submitPatch(
        executor: ExecutorService,
        feedId: Long,
        request: UpdateFeedRequestDto,
        images: Int = 1
    ): Future<ExtractableResponse<Response>> = executor.submit(Callable { patchFeed(feedId, request, images) })

    private fun patchFeed(feedId: Long, request: UpdateFeedRequestDto, images: Int): ExtractableResponse<Response> {
        val spec = RestAssured.given()
            .headers(createAuthHeaders(author.id))
            .contentType(ContentType.MULTIPART)
            .multiPart(jsonPart(request))
        repeat(images) { spec.multiPart(MultipartParts.image("images")) }
        return spec.`when`().patch(PATH, feedId).then().extract()
    }

    private fun jsonPart(request: UpdateFeedRequestDto) =
        MultiPartSpecBuilder(objectMapper.writeValueAsString(request))
            .controlName("request")
            .mimeType(MediaType.APPLICATION_JSON_VALUE)
            .charset(Charsets.UTF_8)
            .build()

    private fun assertErrorBody(response: ExtractableResponse<Response>, errorCode: CommonErrorCode) {
        val expected = """{"code":"${errorCode.code}","message":"${errorCode.message}"}"""
        assertThat(response.statusCode()).isEqualTo(errorCode.status.value())
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), Charsets.UTF_8)).isEqualTo(expected)
    }

    private fun saveDecoyFeed(): SavedFeed = saveFeed(createMember("racedecoy"), listOf("미끼1", "미끼2"), "decoy.jpg")

    private fun saveFeed(member: MemberJpaEntity, tags: List<String>, vararg images: String): SavedFeed {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = ORIGINAL_TITLE, content = "원래 내용", board = createAndSaveBoard(), member = member)
        )
        tags.forEach { feedTagJpaRepository.save(FeedTagJpaEntity(feed = feed, title = it)) }
        val urls = createAndSaveFeedImages(feed, *images)
        return SavedFeed(feed.id!!, urls, FeedRows(ORIGINAL_TITLE, tags, urls))
    }

    private fun rowsOf(feedId: Long): FeedRows = FeedRows(
        title = jdbcTemplate.queryForObject("SELECT title FROM feed WHERE id = ?", String::class.java, feedId)!!,
        tags = jdbcTemplate.queryForList(SELECT_TAG_TITLES, String::class.java, feedId).requireNoNulls(),
        imageUrls = jdbcTemplate.queryForList(SELECT_IMAGE_URLS, String::class.java, feedId).requireNoNulls()
    )

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private fun tagOf(title: String): String = DEADLOCK_REQUESTS.single { it.title == title }.tags!!.single()

    private data class SavedFeed(val id: Long, val imageUrls: List<String>, val rows: FeedRows)

    private data class FeedRows(val title: String, val tags: List<String>, val imageUrls: List<String>)

    private companion object {
        const val PATH = "/api/v1/feeds/{feedId}"
        const val RACERS = 2
        const val POOL_CONNECTIONS = RACERS + 2
        const val TIMEOUT_SECONDS = 30L
        const val FEED_IMAGE_TABLE = "feed_image"
        const val FEED_TAG_TABLE = "feed_tag"
        const val ORIGINAL_TITLE = "원래 제목"
        const val EARLY_TAG = "앞선태그"
        val ORIGINAL_TAGS = listOf("원래1", "원래2")
        val EARLY_REQUEST = UpdateFeedRequestDto(null, null, null, listOf(EARLY_TAG), null)
        val LATE_REQUEST = UpdateFeedRequestDto("늦은 제목", null, null, listOf("늦은태그"), null)
        val DEADLOCK_REQUESTS = listOf(
            UpdateFeedRequestDto("첫째 제목", null, null, listOf("첫째태그"), null),
            UpdateFeedRequestDto("둘째 제목", null, null, listOf("둘째태그"), null)
        )
        const val SELECT_TAG_TITLES = "SELECT title FROM feed_tag WHERE feed_id = ? ORDER BY id"
        const val SELECT_IMAGE_URLS = "SELECT url FROM feed_image WHERE feed_id = ? ORDER BY id"
        const val WAITING_LOCKS_QUERY = "SELECT COUNT(*) FROM performance_schema.data_locks " +
            "WHERE OBJECT_SCHEMA = DATABASE() AND OBJECT_NAME = ? AND LOCK_STATUS = 'WAITING'"
        const val PERFORMANCE_SCHEMA_REQUIRED = "MySQL performance_schema가 꺼져 있다(@@performance_schema = %s). " +
            "이 테스트는 performance_schema.data_locks에서 행 잠금 대기 수를 읽으므로 performance_schema를 켠 MySQL에서 돌려야 한다"
    }
}
