package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedTagJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedTagJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.LockWaits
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

@DisplayName("피드 수정 경합 - 같은 피드에 겹친 PATCH(이미지+태그)는 피드 행 잠금으로 차례로 처리되어 둘 다 200이다 (BUG-20)")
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

    private val lockWaits: LockWaits by lazy { LockWaits(jdbcTemplate) }

    @BeforeEach
    fun requirePerformanceSchema() {
        val performanceSchema = jdbcTemplate.queryForObject("SELECT @@performance_schema", Int::class.java)
        assertThat(performanceSchema).withFailMessage(PERFORMANCE_SCHEMA_REQUIRED, performanceSchema).isEqualTo(1)
    }

    @Test
    @DisplayName(
        "이미지 INSERT가 잠금에 멈춘 PATCH가 피드 행을 쥔 동안 태그만 바꾸는 PATCH가 오면 앞 PATCH가 끝날 때까지 기다렸다가 " +
            "그 결과 위에서 처리되어 둘 다 200이고, 제목은 앞 PATCH, 태그는 뒤 PATCH 값이 남는다"
    )
    fun `updateFeed - 늦게 잠금을 얻은 태그 교체는 앞 PATCH 결과 위에서 처리되어 둘 다 200이다`() {
        val decoy = saveDecoyFeed()
        val feed = saveFeed(author, ORIGINAL_TAGS, "kept.jpg")
        val (first, second) =
            raceInLockOrder(feed.id, FEED_IMAGE_TABLE, TITLE_TAGS_IMAGE_REQUEST to 1, TAGS_ONLY_REQUEST to 0)

        assertThat(listOf(first.statusCode(), second.statusCode())).containsExactly(200, 200)
        val urls = first.path<List<String>>("data.images.url")
        assertThat(urls).hasSize(2).startsWith(feed.imageUrls.single())
        assertThat(second.path<String>("data.title")).isEqualTo(TITLE_TAGS_IMAGE_REQUEST.title)
        assertThat(second.path<List<String>>("data.tags.title")).containsExactly(TAGS_ONLY_TAG)
        assertThat(rowsOf(feed.id)).isEqualTo(FeedRows(TITLE_TAGS_IMAGE_REQUEST.title!!, listOf(TAGS_ONLY_TAG), urls))
        assertThat(rowsOf(decoy.id)).isEqualTo(decoy.rows)
        assertThat(awaitDeletedImageUrls()).isEmpty()
    }

    @Test
    @DisplayName(
        "제목·태그·이미지를 함께 바꾼 PATCH 두 건은 교착 없이 잠금을 얻은 차례대로 둘 다 200이고, " +
            "제목·태그는 뒤 PATCH 값, 이미지는 기존 이미지와 두 PATCH가 올린 이미지가 모두 남는다"
    )
    fun `updateFeed - 겹친 PATCH 두 건은 차례로 처리되어 둘 다 200이고 뒤 PATCH의 제목과 태그가 남는다`() {
        val decoy = saveDecoyFeed()
        val feed = saveFeed(author, ORIGINAL_TAGS, "kept.jpg")
        val (first, second) =
            raceInLockOrder(feed.id, FEED_TAG_TABLE, TITLE_TAG_REQUESTS[0] to 1, TITLE_TAG_REQUESTS[1] to 1)

        assertThat(listOf(first.statusCode(), second.statusCode())).containsExactly(200, 200)
        val secondTitle = TITLE_TAG_REQUESTS[1].title!!
        val urls = second.path<List<String>>("data.images.url")
        assertThat(urls).hasSize(3).startsWith(feed.imageUrls.single())
        assertThat(second.path<List<String>>("data.tags.title")).containsExactly(tagOf(secondTitle))
        assertThat(rowsOf(feed.id)).isEqualTo(FeedRows(secondTitle, listOf(tagOf(secondTitle)), urls))
        assertThat(rowsOf(decoy.id)).isEqualTo(decoy.rows)
        assertThat(awaitDeletedImageUrls()).isEmpty()
    }

    private fun raceInLockOrder(
        feedId: Long,
        parkedOn: String,
        first: Pair<UpdateFeedRequestDto, Int>,
        second: Pair<UpdateFeedRequestDto, Int>
    ): Pair<ExtractableResponse<Response>, ExtractableResponse<Response>> {
        fillConnectionPool(POOL_CONNECTIONS)
        val executor = Executors.newFixedThreadPool(RACERS)
        try {
            dataSource.connection.use { lockHolder ->
                lockFeedRange(lockHolder, parkedOn, feedId)
                val early = submitPatch(executor, feedId, first.first, first.second)
                awaitWaitingLocks(parkedOn, 1)
                val late = submitPatch(executor, feedId, second.first, second.second)
                lockWaits.awaitRowLockWaitsOrDone(RACERS, late)
                lockHolder.commit()
                return early.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to late.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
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

    private fun tagOf(title: String): String = TITLE_TAG_REQUESTS.single { it.title == title }.tags!!.single()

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
        const val TAGS_ONLY_TAG = "앞선태그"
        val ORIGINAL_TAGS = listOf("원래1", "원래2")
        val TAGS_ONLY_REQUEST = UpdateFeedRequestDto(null, null, null, listOf(TAGS_ONLY_TAG), null)
        val TITLE_TAGS_IMAGE_REQUEST = UpdateFeedRequestDto("늦은 제목", null, null, listOf("늦은태그"), null)
        val TITLE_TAG_REQUESTS = listOf(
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
