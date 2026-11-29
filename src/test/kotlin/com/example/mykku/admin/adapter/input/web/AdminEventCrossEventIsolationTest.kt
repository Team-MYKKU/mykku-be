package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.MultipartParts.image
import com.example.mykku.util.MultipartParts.text
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import io.restassured.specification.MultiPartSpecification
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("AdminEventApiController 이벤트 간 격리 통합 테스트")
class AdminEventCrossEventIsolationTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String
    private lateinit var members: List<MemberJpaEntity>
    private var targetId: Long = 0
    private var otherId: Long = 0
    private lateinit var otherBefore: Map<String, List<Long>>

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        members = listOf("memberA", "memberB", "memberC").map {
            createAndSaveMember(memberId = it, email = "$it@example.com", socialId = "$it-social")
        }
        targetId = seedEvent("target")
        otherId = seedEvent("other")
        assertThat(targetId).`as`("대상 이벤트 id가 더 작아야 대상 id 이상을 지우는 범위 오류가 드러난다").isLessThan(otherId)
        otherBefore = rowIdsOf(otherId)
        assertThat(otherBefore.values).allSatisfy { assertThat(it).isNotEmpty() }
    }

    @Test
    @DisplayName("당첨자 재지정 - 대상 이벤트에서 빠진 회원의 참여·당첨만 지우고, 같은 회원이 당첨된 다른 이벤트의 행은 그대로다")
    fun `setWinners - 재지정은 다른 이벤트의 참여·당첨·공지·이미지·출석·응모를 바꾸지 않는다`() {
        putWinners(targetId, listOf("memberA", "memberC"))
            .statusCode(200)
            .body("message", equalTo("당첨자가 성공적으로 선정되었습니다."))
            .body("data.addedCount", equalTo(1))
            .body("data.keptCount", equalTo(1))
            .body("data.removedCount", equalTo(1))

        assertThat(winnerMemberIdsOf(targetId)).containsExactlyInAnyOrder("memberA", "memberC")
        assertThat(participationMemberIdsOf(targetId)).containsExactlyInAnyOrder("memberA", "memberC")
        assertThat(rowIdsOf(otherId)).isEqualTo(otherBefore)
    }

    @Test
    @DisplayName("이벤트 수정 - 대상 이벤트의 상세 이미지만 교체하고, 다른 이벤트의 이미지와 나머지 행은 그대로다")
    fun `update - 이미지 교체는 다른 이벤트의 참여·당첨·공지·이미지·출석·응모를 바꾸지 않는다`() {
        val keptUrl = imageUrlsOf(targetId)[1]
        val parts = basicParts() + keepParts(listOf(keptUrl)) + image("newImages") + image("thumbnailImage")

        putEvent(targetId, parts)
            .statusCode(200)
            .body("message", equalTo("이벤트가 수정되었습니다"))

        val newImageUrl = testImageUploadService.uploadedUrls.single { it.contains("/event-images/image-") }
        assertThat(imageUrlsOf(targetId)).containsExactly(keptUrl, newImageUrl)
        assertThat(rowIdsOf(otherId)).isEqualTo(otherBefore)
    }

    @Test
    @DisplayName("이벤트 삭제 - 대상 이벤트와 그 참여·당첨·공지·이미지·출석·응모만 지우고, 다른 이벤트의 행은 그대로다")
    fun `delete - 삭제는 다른 이벤트의 참여·당첨·공지·이미지·출석·응모를 바꾸지 않는다`() {
        RestAssured.given()
            .sessionId(adminSessionId)
            .`when`()
            .delete("/admin/api/v1/events/{eventId}", targetId)
            .then()
            .statusCode(200)
            .body("message", equalTo("이벤트가 삭제되었습니다"))

        assertThat(rowIdsOf(targetId)).isEqualTo(EVENT_KEY_COLUMNS.mapValues { emptyList<Long>() })
        assertThat(rowIdsOf(otherId)).isEqualTo(otherBefore)
    }

    private fun seedEvent(slug: String): Long {
        val event = EventJpaEntity(
            title = "$slug 이벤트",
            startedAt = STARTED_AT,
            expiredAt = EXPIRED_AT,
            thumbnailUrl = "$BUCKET_URL/event-images/$slug-thumbnail.jpg",
            type = EventType.ATTENDANCE
        )
        val eventId = eventJpaRepository.save(event).id!!
        putWinners(eventId, listOf("memberA", "memberB")).statusCode(200)
        putAnnouncement(eventId)
        insertImages(eventId, slug)
        members.forEach { insertAttendance(eventId, it.id) }
        members.forEach { insertEntry(eventId, it.id) }
        return eventId
    }

    private fun putWinners(eventId: Long, memberIds: List<String>): ValidatableResponse {
        return RestAssured.given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(mapOf("memberIds" to memberIds, "dryRun" to false))
            .`when`()
            .put("/admin/api/v1/events/{eventId}/winners", eventId)
            .then()
    }

    private fun putAnnouncement(eventId: Long) {
        RestAssured.given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(mapOf("title" to "발표", "content" to "축하합니다", "announcedAt" to "2025-02-01"))
            .`when`()
            .put("/admin/api/v1/events/{eventId}/winner-announcement", eventId)
            .then()
            .statusCode(200)
    }

    private fun putEvent(eventId: Long, parts: List<MultiPartSpecification>): ValidatableResponse {
        var spec = RestAssured.given()
            .sessionId(adminSessionId)
            .contentType("multipart/form-data")
        parts.forEach { spec = spec.multiPart(it) }
        return spec.`when`().put("/admin/api/v1/events/{eventId}", eventId).then()
    }

    private fun basicParts(): List<MultiPartSpecification> {
        return listOf(
            text("title", "수정한 이벤트"),
            text("startedAt", "2025-01-01T00:00:00"),
            text("expiredAt", "2025-01-31T00:00:00")
        )
    }

    private fun keepParts(urls: List<String>): List<MultiPartSpecification> {
        return listOf(text("_keepImageUrls", "on")) + urls.map { text("keepImageUrls", it) }
    }

    private fun insertImages(eventId: Long, slug: String) {
        (0..1).forEach { index ->
            jdbcTemplate.update(
                "INSERT INTO event_image (url, order_index, event_id, created_at, updated_at) " +
                    "VALUES (?, ?, ?, NOW(6), NOW(6))",
                "$BUCKET_URL/event-images/$slug-$index.jpg",
                index,
                eventId
            )
        }
    }

    private fun insertAttendance(eventId: Long, memberPk: Long) {
        jdbcTemplate.update(
            "INSERT INTO event_attendance (event_id, member_id, attendance_date, created_at, updated_at) " +
                "VALUES (?, ?, ?, NOW(6), NOW(6))",
            eventId,
            memberPk,
            "2025-01-02"
        )
    }

    private fun insertEntry(eventId: Long, memberPk: Long) {
        jdbcTemplate.update(
            "INSERT INTO event_entry (event_id, member_id, created_at, updated_at) VALUES (?, ?, NOW(6), NOW(6))",
            eventId,
            memberPk
        )
    }

    private fun rowIdsOf(eventId: Long): Map<String, List<Long>> {
        return EVENT_KEY_COLUMNS.mapValues { (table, keyColumn) ->
            val sql = "SELECT id FROM $table WHERE $keyColumn = ? ORDER BY id"
            jdbcTemplate.queryForList(sql, Long::class.java, eventId).requireNoNulls()
        }
    }

    private fun winnerMemberIdsOf(eventId: Long): List<String?> {
        return jdbcTemplate.queryForList(
            "SELECT m.member_id FROM event_winner w JOIN event_participation p ON p.id = w.participation_id " +
                "LEFT JOIN member m ON m.id = p.member_id WHERE w.event_id = ?",
            String::class.java,
            eventId
        )
    }

    private fun participationMemberIdsOf(eventId: Long): List<String?> {
        return jdbcTemplate.queryForList(
            "SELECT m.member_id FROM event_participation p LEFT JOIN member m ON m.id = p.member_id " +
                "WHERE p.event_id = ?",
            String::class.java,
            eventId
        )
    }

    private fun imageUrlsOf(eventId: Long): List<String> {
        return jdbcTemplate.queryForList(
            "SELECT url FROM event_image WHERE event_id = ? ORDER BY order_index",
            String::class.java,
            eventId
        ).requireNoNulls()
    }

    companion object {
        private const val BUCKET_URL = "https://test-bucket.s3.amazonaws.com"
        private val EVENT_KEY_COLUMNS = mapOf(
            "event" to "id",
            "event_participation" to "event_id",
            "event_winner" to "event_id",
            "event_winner_announcement" to "event_id",
            "event_image" to "event_id",
            "event_attendance" to "event_id",
            "event_entry" to "event_id"
        )
        private val STARTED_AT = LocalDateTime.of(2025, 1, 1, 0, 0)
        private val EXPIRED_AT = LocalDateTime.of(2025, 1, 31, 0, 0)
    }
}
