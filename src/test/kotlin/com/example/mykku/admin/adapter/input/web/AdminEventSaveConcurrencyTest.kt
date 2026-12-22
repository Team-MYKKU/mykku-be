package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.LockWaits
import com.example.mykku.util.MultipartParts.image
import com.example.mykku.util.MultipartParts.text
import com.example.mykku.util.RowLockBlocker
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.MultiPartSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName("어드민 이벤트 수정·당첨자 지정 경합 - 이벤트 행 잠금으로 차례로 처리해 서로 덮어쓰지 않고 차례로 보낸 것과 같은 응답이다 (BUG-57)")
class AdminEventSaveConcurrencyTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private val executor = Executors.newFixedThreadPool(RACERS)
    private lateinit var lockWaits: LockWaits
    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        lockWaits = LockWaits(jdbcTemplate).also { it.requirePerformanceSchema() }
        fillConnectionPool(RACERS + 2)
        adminSessionId = getAdminSessionId()
    }

    @AfterEach
    fun tearDown() {
        executor.shutdownNow()
    }

    @Test
    fun `수정이 잡고 있는 동안 온 당첨자 지정은 수정이 바꾼 제목을 되돌리지 않고 둘 다 200이다`() {
        val eventId = saveEvent()
        val image = saveImages(eventId, 1).single()
        val winner = member("winner")

        val (update, selection) = race(
            "event_image" to imageIdOf(image),
            { put(eventId, keep = listOf(image), title = NEW_TITLE) },
            { putWinners(eventId, winner) }
        )

        assertThat(listOf(update.statusCode, selection.statusCode)).containsOnly(200)
        assertThat(selection.path<String>("data.eventTitle")).isEqualTo(NEW_TITLE)
        assertThat(eventRow(eventId)).containsExactly(NEW_TITLE, WINNER_SELECTED, EXPIRED_AT)
    }

    @Test
    fun `당첨자 지정이 잡고 있는 동안 온 기간 변경 수정은 차례로 보낸 것처럼 400 EV105이고 기간이 그대로다`() {
        val eventId = saveEvent()
        val winner = member("winner")

        val (selection, update) = race(
            "member" to winner.id,
            { putWinners(eventId, winner) },
            { put(eventId, keep = emptyList(), expiredAt = "2026-02-01T00:00:00") }
        )

        assertThat(selection.statusCode).isEqualTo(200)
        ErrorResponseBytes.assertExact(update, EventErrorCode.PERIOD_LOCKED_AFTER_WINNER_SELECTED)
        assertThat(eventRow(eventId)).containsExactly(TITLE, WINNER_SELECTED, EXPIRED_AT)
    }

    @Test
    fun `당첨자 지정이 잡고 있는 동안 온 제목 수정은 200이고 WINNER_SELECTED를 되돌리지 않아 당첨 여부 조회가 200이다`() {
        val eventId = saveEvent()
        val winner = member("winner")

        val (selection, update) = race(
            "member" to winner.id,
            { putWinners(eventId, winner) },
            { put(eventId, keep = emptyList(), title = NEW_TITLE) }
        )

        assertThat(listOf(selection.statusCode, update.statusCode)).containsOnly(200)
        assertThat(eventRow(eventId)).containsExactly(NEW_TITLE, WINNER_SELECTED, EXPIRED_AT)
        assertThat(myWinnerStatus(eventId, winner).statusCode).isEqualTo(200)
    }

    @Test
    fun `같은 수정 폼을 겹쳐 두 번 보내면 둘 다 200이고 이미지는 유지한 이미지와 뒤 요청의 새 이미지다`() {
        val eventId = saveEvent()
        val kept = saveImages(eventId, 1).single()

        val (first, second) = race(
            "event_image" to imageIdOf(kept),
            { put(eventId, keep = listOf(kept), newImages = 1) },
            { put(eventId, keep = listOf(kept), newImages = 1) }
        )

        assertThat(listOf(first.statusCode, second.statusCode)).containsOnly(200)
        assertThat(imageUrlsOf(eventId)).containsExactly(kept, testImageUploadService.uploadedUrls.last())
        assertThat(awaitDeletedImageUrls()).isEmpty()
    }

    @Test
    fun `뒤 수정이 앞 수정에서 뺀 이미지를 유지 목록에 두면 차례로 보낸 것처럼 400 EV104이고 앞 수정 결과가 남는다`() {
        val eventId = saveEvent()
        val (kept, dropped) = saveImages(eventId, 2)

        val (first, second) = race(
            "event_image" to imageIdOf(dropped),
            { put(eventId, keep = listOf(kept)) },
            { put(eventId, keep = listOf(kept, dropped)) }
        )

        assertThat(first.statusCode).isEqualTo(200)
        ErrorResponseBytes.assertExact(second, EventErrorCode.INVALID_KEEP_IMAGE_URLS)
        assertThat(imageUrlsOf(eventId)).containsExactly(kept)
    }

    private fun race(
        parkedRow: Pair<String, Long>,
        early: () -> Response,
        late: () -> Response
    ): Pair<Response, Response> =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock(parkedRow.first, parkedRow.second)
            val earlyRequest = executor.submit(Callable { early() })
            lockWaits.awaitRowLockWaits(1)
            val lateRequest = executor.submit(Callable { late() })
            lockWaits.awaitRowLockWaitsOrDone(RACERS, lateRequest)
            blocker.commit()
            earlyRequest.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to lateRequest.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

    private fun put(
        eventId: Long,
        keep: List<String>,
        title: String = TITLE,
        expiredAt: String = EXPIRED_AT_TEXT,
        newImages: Int = 0
    ): Response {
        val parts = formParts(title, expiredAt) + keepParts(keep) + List(newImages) { image("newImages") }
        var spec = RestAssured.given().sessionId(adminSessionId).contentType("multipart/form-data")
        parts.forEach { spec = spec.multiPart(it) }
        return spec.`when`().put("/admin/api/v1/events/{eventId}", eventId)
    }

    private fun formParts(title: String, expiredAt: String): List<MultiPartSpecification> =
        listOf(text("title", title), text("startedAt", STARTED_AT_TEXT), text("expiredAt", expiredAt))

    private fun keepParts(urls: List<String>): List<MultiPartSpecification> =
        listOf(text("_keepImageUrls", "on")) + urls.map { text("keepImageUrls", it) }

    private fun putWinners(eventId: Long, winner: MemberJpaEntity): Response = RestAssured.given()
        .sessionId(adminSessionId)
        .contentType(ContentType.JSON)
        .body(mapOf("memberIds" to listOf(winner.memberId), "dryRun" to false))
        .`when`()
        .put("/admin/api/v1/events/{eventId}/winners", eventId)

    private fun myWinnerStatus(eventId: Long, member: MemberJpaEntity): Response = RestAssured.given()
        .headers(createAuthHeaders(member.id))
        .`when`()
        .get("/api/v1/events/{eventId}/my-winner-status", eventId)

    private fun saveEvent(): Long = eventJpaRepository.save(
        EventJpaEntity(
            title = TITLE, startedAt = STARTED_AT, expiredAt = EXPIRED_AT,
            status = EventStatusType.ACTIVE, thumbnailUrl = "https://example.com/event.jpg"
        )
    ).id!!

    private fun saveImages(eventId: Long, count: Int): List<String> = (0 until count).map { index ->
        val url = "https://test-bucket.s3.amazonaws.com/event-images/race-$index.jpg"
        jdbcTemplate.update(INSERT_IMAGE, url, index, eventId)
        url
    }

    private fun member(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = "$memberId-social")

    private fun imageIdOf(url: String): Long =
        jdbcTemplate.queryForObject("SELECT id FROM event_image WHERE url = ?", Long::class.java, url)!!

    private fun imageUrlsOf(eventId: Long): List<String?> = jdbcTemplate.queryForList(
        "SELECT url FROM event_image WHERE event_id = ? ORDER BY order_index", String::class.java, eventId
    )

    private fun eventRow(eventId: Long): List<Any?> = jdbcTemplate.queryForObject(
        "SELECT title, status, expired_at FROM event WHERE id = ?",
        { rs, _ -> listOf(rs.getString(1), rs.getString(2), rs.getObject(3, LocalDateTime::class.java)) },
        eventId
    )!!

    private companion object {
        const val RACERS = 2
        const val TIMEOUT_SECONDS = 30L
        const val TITLE = "이벤트"
        const val NEW_TITLE = "바뀐 이벤트"
        const val STARTED_AT_TEXT = "2026-01-01T00:00:00"
        const val EXPIRED_AT_TEXT = "2026-01-31T00:00:00"
        const val INSERT_IMAGE = "INSERT INTO event_image (url, order_index, event_id, created_at, updated_at) " +
            "VALUES (?, ?, ?, NOW(), NOW())"
        val WINNER_SELECTED = EventStatusType.WINNER_SELECTED.name
        val STARTED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 0, 0)
        val EXPIRED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 31, 0, 0)
    }
}
