package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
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

@DisplayName("어드민 콘테스트 수정·수상자 선정 경합 - 콘테스트 행 잠금으로 차례로 처리해 서로 덮어쓰지 않고 차례로 보낸 것과 같은 응답이다 (BUG-57)")
class AdminContestSaveConcurrencyTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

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
    fun `수정이 잡고 있는 동안 온 수상자 선정은 수정이 바꾼 제목을 되돌리지 않고 둘 다 200이다`() {
        val contestId = saveContest()
        val image = saveImages(contestId, 1).single()
        val entry = participate(contestId, "winner")

        val (update, selection) = race(
            "contest_image" to imageIdOf(image),
            { put(contestId, keep = listOf(image), title = NEW_TITLE) },
            { postWinners(contestId, entry.participationId) }
        )

        assertThat(listOf(update.statusCode, selection.statusCode)).containsOnly(200)
        assertThat(selection.path<String>("data.contestTitle")).isEqualTo(NEW_TITLE)
        assertThat(contestRow(contestId)).containsExactly(NEW_TITLE, WINNER_SELECTED, EXPIRED_AT)
    }

    @Test
    fun `수상자 선정이 잡고 있는 동안 온 기간 변경 수정은 차례로 보낸 것처럼 400 CN116이고 기간이 그대로다`() {
        val contestId = saveContest()
        val entry = participate(contestId, "winner")

        val (selection, update) = race(
            "contest_participation" to entry.participationId,
            { postWinners(contestId, entry.participationId) },
            { put(contestId, keep = emptyList(), expiredAt = "2026-02-01T00:00:00") }
        )

        assertThat(selection.statusCode).isEqualTo(200)
        ErrorResponseBytes.assertExact(update, ContestErrorCode.PERIOD_OR_TAGS_LOCKED_AFTER_WINNER_SELECTED)
        assertThat(contestRow(contestId)).containsExactly(TITLE, WINNER_SELECTED, EXPIRED_AT)
    }

    @Test
    fun `수상자 선정이 잡고 있는 동안 온 제목 수정은 200이고 WINNER_SELECTED를 되돌리지 않아 수상 여부 조회가 200이다`() {
        val contestId = saveContest()
        val entry = participate(contestId, "winner")

        val (selection, update) = race(
            "contest_participation" to entry.participationId,
            { postWinners(contestId, entry.participationId) },
            { put(contestId, keep = emptyList(), title = NEW_TITLE) }
        )

        assertThat(listOf(selection.statusCode, update.statusCode)).containsOnly(200)
        assertThat(contestRow(contestId)).containsExactly(NEW_TITLE, WINNER_SELECTED, EXPIRED_AT)
        assertThat(myWinnerStatus(contestId, entry.memberPk).statusCode).isEqualTo(200)
    }

    @Test
    fun `같은 수정 폼을 겹쳐 두 번 보내면 둘 다 200이고 이미지는 유지한 이미지와 뒤 요청의 새 이미지다`() {
        val contestId = saveContest()
        val kept = saveImages(contestId, 1).single()

        val (first, second) = race(
            "contest_image" to imageIdOf(kept),
            { put(contestId, keep = listOf(kept), newImages = 1) },
            { put(contestId, keep = listOf(kept), newImages = 1) }
        )

        assertThat(listOf(first.statusCode, second.statusCode)).containsOnly(200)
        assertThat(imageUrlsOf(contestId)).containsExactly(kept, testImageUploadService.uploadedUrls.last())
        assertThat(awaitDeletedImageUrls()).isEmpty()
    }

    @Test
    fun `뒤 수정이 앞 수정에서 뺀 이미지를 유지 목록에 두면 차례로 보낸 것처럼 400 CN112이고 앞 수정 결과가 남는다`() {
        val contestId = saveContest()
        val (kept, dropped) = saveImages(contestId, 2)

        val (first, second) = race(
            "contest_image" to imageIdOf(dropped),
            { put(contestId, keep = listOf(kept)) },
            { put(contestId, keep = listOf(kept, dropped)) }
        )

        assertThat(first.statusCode).isEqualTo(200)
        ErrorResponseBytes.assertExact(second, ContestErrorCode.INVALID_KEEP_IMAGE_URLS)
        assertThat(imageUrlsOf(contestId)).containsExactly(kept)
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
        contestId: Long,
        keep: List<String>,
        title: String = TITLE,
        expiredAt: String = EXPIRED_AT_TEXT,
        newImages: Int = 0
    ): Response {
        val parts = formParts(title, expiredAt) + keepParts(keep) + List(newImages) { image("newImages") }
        var spec = RestAssured.given().sessionId(adminSessionId).contentType("multipart/form-data")
        parts.forEach { spec = spec.multiPart(it) }
        return spec.`when`().put("/admin/api/v1/contests/{contestId}", contestId)
    }

    private fun formParts(title: String, expiredAt: String): List<MultiPartSpecification> = listOf(
        text("title", title), text("startedAt", STARTED_AT_TEXT), text("expiredAt", expiredAt), text("tags", TAG)
    )

    private fun keepParts(urls: List<String>): List<MultiPartSpecification> =
        listOf(text("_keepImageUrls", "on")) + urls.map { text("keepImageUrls", it) }

    private fun postWinners(contestId: Long, participationId: Long): Response = RestAssured.given()
        .sessionId(adminSessionId)
        .contentType(ContentType.JSON)
        .body(mapOf("winners" to listOf(mapOf("participationId" to participationId, "winnerRank" to 1))))
        .`when`()
        .post("/admin/api/v1/contests/{contestId}/winners", contestId)

    private fun myWinnerStatus(contestId: Long, memberPk: Long): Response = RestAssured.given()
        .headers(createAuthHeaders(memberPk))
        .`when`()
        .get("/api/v1/contests/{contestId}/my-winner-status", contestId)

    private fun saveContest(): Long {
        val contest = contestJpaRepository.save(
            ContestJpaEntity(
                title = TITLE, startedAt = STARTED_AT, expiredAt = EXPIRED_AT,
                status = ContestStatusType.ACTIVE, thumbnailUrl = "https://example.com/contest.jpg"
            )
        )
        jdbcTemplate.update(INSERT_TAG, TAG, contest.id)
        return contest.id!!
    }

    private fun saveImages(contestId: Long, count: Int): List<String> = (0 until count).map { index ->
        val url = "https://test-bucket.s3.amazonaws.com/contest-images/race-$index.jpg"
        jdbcTemplate.update(INSERT_IMAGE, url, index, contestId)
        url
    }

    private fun participate(contestId: Long, key: String): Entry {
        val member = createAndSaveMember(
            memberId = key, nickname = "회원-$key", email = "$key@example.com", socialId = "social-$key"
        )
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "참여작-$key", content = "참여작 내용", member = member, board = createAndSaveBoard())
        )
        val contest = contestJpaRepository.findById(contestId).orElseThrow()
        val participation = ContestParticipationJpaEntity(member = member, contest = contest, feed = feed)
        return Entry(contestParticipationJpaRepository.save(participation).id!!, member.id)
    }

    private fun imageIdOf(url: String): Long =
        jdbcTemplate.queryForObject("SELECT id FROM contest_image WHERE url = ?", Long::class.java, url)!!

    private fun imageUrlsOf(contestId: Long): List<String?> = jdbcTemplate.queryForList(
        "SELECT url FROM contest_image WHERE contest_id = ? ORDER BY order_index", String::class.java, contestId
    )

    private fun contestRow(contestId: Long): List<Any?> = jdbcTemplate.queryForObject(
        "SELECT title, status, expired_at FROM contest WHERE id = ?",
        { rs, _ -> listOf(rs.getString(1), rs.getString(2), rs.getObject(3, LocalDateTime::class.java)) },
        contestId
    )!!

    private data class Entry(val participationId: Long, val memberPk: Long)

    private companion object {
        const val RACERS = 2
        const val TIMEOUT_SECONDS = 30L
        const val TITLE = "콘테스트"
        const val NEW_TITLE = "바뀐 콘테스트"
        const val TAG = "덕질"
        const val STARTED_AT_TEXT = "2026-01-01T00:00:00"
        const val EXPIRED_AT_TEXT = "2026-01-31T00:00:00"
        const val INSERT_TAG =
            "INSERT INTO contest_tag (title, contest_id, created_at, updated_at) VALUES (?, ?, NOW(), NOW())"
        const val INSERT_IMAGE = "INSERT INTO contest_image (url, order_index, contest_id, created_at, updated_at) " +
            "VALUES (?, ?, ?, NOW(), NOW())"
        val WINNER_SELECTED = ContestStatusType.WINNER_SELECTED.name
        val STARTED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 0, 0)
        val EXPIRED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 31, 0, 0)
    }
}
