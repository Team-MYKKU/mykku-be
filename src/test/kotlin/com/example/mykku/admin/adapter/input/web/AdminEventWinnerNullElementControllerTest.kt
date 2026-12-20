package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8
import java.time.LocalDateTime

@DisplayName("어드민 당첨자 저장 - memberIds의 null 원소는 빈 줄처럼 무시하고, null뿐이면 빈 입력과 같은 400 EV401이다 (BUG-48)")
class AdminEventWinnerNullElementControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String
    private var eventId = 0L

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        createAndSaveMember(memberId = "memberA", email = "a@example.com", socialId = "a1")
        eventId = saveEvent(PAST).id!!
    }

    @Test
    fun `null 원소가 섞이면 그 원소만 빼고 저장해 200이고 당첨자는 나머지 회원뿐이다`() {
        val response = putWinners(eventId, """["memberA",null]""", dryRun = false)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.jsonPath().getList<String>("data.entries.memberId")).containsExactly("memberA")
        assertThat(response.jsonPath().getInt("data.addedCount")).isEqualTo(1)
        assertThat(winnerMemberIds()).containsExactly("memberA")
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["""[null,"memberA"]""", """["memberA",null]""", """[null,"memberA",null]"""])
    fun `null 원소가 섞인 미리보기 응답은 그 자리에 빈 줄을 보낸 응답과 바이트가 같다`(memberIds: String) {
        val withNull = putWinners(eventId, memberIds, dryRun = true)
        val withBlank = putWinners(eventId, memberIds.replace("null", "\"\""), dryRun = true)

        assertThat(withNull.statusCode).isEqualTo(200)
        assertThat(body(withNull)).isEqualTo(body(withBlank))
        assertThat(winnerMemberIds()).isEmpty()
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["[null]", "[null,null]", """[null,""," "]"""])
    fun `null 원소와 빈 값뿐이면 빈 입력과 같은 400 EV401이고 아무것도 저장하지 않는다`(memberIds: String) {
        ErrorResponseBytes.assertExact(putWinners(eventId, memberIds, dryRun = false), EventErrorCode.EMPTY_WINNERS)
        ErrorResponseBytes.assertExact(putWinners(eventId, memberIds, dryRun = true), EventErrorCode.EMPTY_WINNERS)
        assertThat(winnerMemberIds()).isEmpty()
    }

    @Test
    fun `없는 이벤트와 아직 끝나지 않은 이벤트는 null 원소가 있어도 지금처럼 404 EV001과 400 EV103이 EV401보다 먼저다`() {
        val running = saveEvent(FUTURE).id!!

        listOf("[null]", """["memberA",null]""").forEach { memberIds ->
            listOf(false, true).forEach { dryRun ->
                val missing = putWinners(MISSING_EVENT_ID, memberIds, dryRun)
                ErrorResponseBytes.assertExact(missing, EventErrorCode.EVENT_NOT_FOUND)
                ErrorResponseBytes.assertExact(putWinners(running, memberIds, dryRun), EventErrorCode.EVENT_NOT_EXPIRED)
            }
        }
    }

    @Test
    fun `memberIds 자체가 null이거나 없으면 지금처럼 JSON 해석 실패의 400 C101 기본 문구다`() {
        ErrorResponseBytes.assertExact(putWinners(eventId, "null", false), CommonErrorCode.INVALID_INPUT)
        ErrorResponseBytes.assertExact(put(eventId, """{"dryRun":false}"""), CommonErrorCode.INVALID_INPUT)
    }

    @Test
    fun `null 원소도 개수 제한(1000개)에 들어 1001개면 지금처럼 400 C101 개수 메시지다`() {
        val memberIds = (List(1000) { "\"member$it\"" } + "null").joinToString(",", "[", "]")

        val response = putWinners(eventId, memberIds, dryRun = true)

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_INPUT, SIZE_MESSAGE)
    }

    private fun saveEvent(expiredAt: LocalDateTime): EventJpaEntity = eventJpaRepository.save(
        EventJpaEntity(
            title = "당첨 이벤트",
            startedAt = PAST.minusDays(30),
            expiredAt = expiredAt,
            status = EventStatusType.ACTIVE,
            thumbnailUrl = "https://example.com/thumbnail.jpg"
        )
    )

    private fun putWinners(eventId: Long, memberIds: String, dryRun: Boolean): Response =
        put(eventId, """{"memberIds":$memberIds,"dryRun":$dryRun}""")

    private fun put(eventId: Long, json: String): Response =
        RestAssured.given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(json)
            .`when`()
            .put("/admin/api/v1/events/{eventId}/winners", eventId)

    private fun winnerMemberIds(): List<String?> = jdbcTemplate.queryForList(
        "SELECT m.member_id FROM event_winner w JOIN event_participation p ON p.id = w.participation_id " +
            "JOIN member m ON m.id = p.member_id",
        String::class.java
    )

    private fun body(response: Response): String = String(response.asByteArray(), UTF_8)

    private companion object {
        const val MISSING_EVENT_ID = 999_999L
        const val SIZE_MESSAGE = "당첨자는 한 번에 최대 1000명까지 지정할 수 있습니다"
        val PAST: LocalDateTime = LocalDateTime.of(2026, 1, 31, 23, 59, 59)
        val FUTURE: LocalDateTime = LocalDateTime.of(2099, 1, 31, 23, 59, 59)
    }
}
