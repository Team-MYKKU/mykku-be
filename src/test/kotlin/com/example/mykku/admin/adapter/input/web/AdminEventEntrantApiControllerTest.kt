package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.util.KstTime
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.application.usecase.DrawEventEntrantsUseCaseImpl
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.path.json.JsonPath
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationContext
import org.springframework.jdbc.core.JdbcTemplate
import java.security.SecureRandom
import java.time.Clock
import java.time.LocalDateTime
import java.util.random.RandomGenerator

@DisplayName("AdminEventEntrantApiController 통합 테스트(응모자 무작위 추첨)")
class AdminEventEntrantApiControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var clock: Clock

    @Autowired
    private lateinit var applicationContext: ApplicationContext

    private lateinit var adminSessionId: String
    private lateinit var event: EventJpaEntity
    private lateinit var eligible: List<MemberJpaEntity>

    @BeforeEach
    fun enterAndEnd() {
        adminSessionId = getAdminSessionId()
        event = saveEvent(EventType.ENTRY, expiredAt = KstTime.now(clock).plusDays(1))
        eligible = listOf("drawa", "drawb", "drawc", "drawd").map { member(it) }
        val leaver = member("leaver")
        (eligible + leaver).forEach { enter(it).statusCode(200) }
        withdraw(leaver)
        val noMemberId = createAndSaveEmailMember(email = "noid@example.com", password = "pw", nickname = "아이디없음")
        val noNickname = createAndSaveEmailMember(email = "nonick@example.com", password = "pw", memberId = "nonick")
        listOf(noMemberId, noNickname).forEach { insertEntry(event.id!!, it.id) }
        endEvent(event.id!!)
    }

    @Test
    @DisplayName("뽑은 수는 count이고, 대상(탈퇴하지 않았고 아이디·닉네임이 있는 응모자)의 부분집합이며 중복이 없고 닉네임을 함께 준다")
    fun `draw - 시드와 무관한 성질`() {
        val body = draw(event.id!!, 3).statusCode(200).extract().jsonPath()

        val winners = winnersOf(body)
        assertThat(winners.keys).hasSize(3)
        assertThat(eligibleNicknames()).containsAllEntriesOf(winners)
        assertThat(body.getList<String>("data.winners.memberId")).doesNotHaveDuplicates()
        assertThat(body.getLong("data.eventId")).isEqualTo(event.id)
        assertThat(body.getInt("data.entrantCount")).`as`("탈퇴자·아이디 없는 회원·닉네임 없는 회원 행 포함").isEqualTo(7)
        assertThat(body.getInt("data.eligibleCount")).isEqualTo(4)
    }

    @Test
    @DisplayName("count가 대상 수보다 많으면 대상 전부를 중복 없이 주고, 탈퇴자와 아이디나 닉네임이 없는 회원은 빠진다")
    fun `draw - count가 대상보다 많음`() {
        val body = draw(event.id!!, 1000).statusCode(200).extract().jsonPath()

        assertThat(body.getList<String>("data.winners.memberId"))
            .containsExactlyInAnyOrderElementsOf(eligible.map { it.memberId })
        assertThat(winnersOf(body)).isEqualTo(eligibleNicknames())
    }

    @Test
    @DisplayName("count 1이면 대상 중 한 명이다")
    fun `draw - 한 명`() {
        val body = draw(event.id!!, 1).statusCode(200).extract().jsonPath()

        val memberIds = body.getList<String>("data.winners.memberId")

        assertThat(memberIds).hasSize(1)
        assertThat(eligible.map { it.memberId }).containsAll(memberIds)
    }

    @Test
    @DisplayName("응모자가 없는 종료된 응모 이벤트는 빈 목록과 0건이다")
    fun `draw - 응모 0명`() {
        val empty = saveEvent(EventType.ENTRY, expiredAt = KstTime.now(clock).minusDays(1))

        draw(empty.id!!, 5)
            .statusCode(200)
            .body("data.eventId", equalTo(empty.id!!.toInt()))
            .body("data.entrantCount", equalTo(0))
            .body("data.eligibleCount", equalTo(0))
            .body("data.winners.size()", equalTo(0))
    }

    @Test
    @DisplayName("추첨은 저장하지 않는다: 여러 번 뽑아도 참여·당첨·응모 행과 이벤트 상태가 그대로다")
    fun `draw - 저장하지 않음`() {
        val before = storedState()

        repeat(3) { draw(event.id!!, 2).statusCode(200) }

        assertThat(storedState()).isEqualTo(before)
        assertThat(before.getValue("event_entry")).isEqualTo(7)
    }

    @Test
    @DisplayName(
        "대상 전원을 뽑아 기존 당첨자 확인(dryRun)에 넣으면 모두 OK(PROFILE_INCOMPLETE 없음)이고 닉네임이 추첨 결과와 같으며, " +
            "저장하면 기존 당첨자 흐름대로 나온다(D18)"
    )
    fun `draw - dryRun과 저장으로 이어진다`() {
        val drawn = winnersOf(draw(event.id!!, 1000).statusCode(200).extract().jsonPath())

        val checked = putWinners(drawn.keys.toList(), dryRun = true).statusCode(200).extract().jsonPath()
        assertThat(checked.getList<String>("data.entries.result")).containsOnly("OK")
        val checkedNicknames = checked.getList<String>("data.entries.memberId")
            .zip(checked.getList<String>("data.entries.nickname"))
        assertThat(checkedNicknames).containsExactlyInAnyOrderElementsOf(drawn.toList())

        putWinners(drawn.keys.toList(), dryRun = false).statusCode(200)
        RestAssured.given().`when`().get("/api/v1/events/{eventId}/winners", event.id).then().statusCode(200)
            .body("data.winners.memberId", containsInAnyOrder(*drawn.keys.toTypedArray()))
        assertThat(drawn).hasSize(4)
        assertThat(storedState().getValue("event_entry")).isEqualTo(7)
    }

    @Test
    @DisplayName("종료 전인 응모 이벤트는 EV103이다")
    fun `draw - 종료 전`() {
        val inProgress = saveEvent(EventType.ENTRY, expiredAt = KstTime.now(clock).plusDays(1))

        draw(inProgress.id!!, 1).statusCode(400).body("code", equalTo(EventErrorCode.EVENT_NOT_EXPIRED.code))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(value = EventType::class, names = ["ENTRY"], mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("ENTRY가 아닌 이벤트는 종료 전이어도 EV108이다")
    fun `draw - 응모 이벤트가 아님`(type: EventType) {
        val ended = saveEvent(type, expiredAt = KstTime.now(clock).minusDays(1))
        val inProgress = saveEvent(type, expiredAt = KstTime.now(clock).plusDays(1))

        draw(ended.id!!, 1).statusCode(400).body("code", equalTo(EventErrorCode.EVENT_TYPE_MISMATCH.code))
        draw(inProgress.id!!, 1).statusCode(400).body("code", equalTo(EventErrorCode.EVENT_TYPE_MISMATCH.code))
    }

    @Test
    @DisplayName("없는 이벤트는 EV001이다")
    fun `draw - 없는 이벤트`() {
        draw(MISSING_EVENT_ID, 1).statusCode(404).body("code", equalTo(EventErrorCode.EVENT_NOT_FOUND.code))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(
        strings = [
            "{\"count\":0}", "{\"count\":1001}", "{\"count\":-1}",
            "{}", "{\"count\":null}", "{\"count\":\"x\"}", ""
        ]
    )
    @DisplayName("count가 1~1000 밖이거나 없거나 숫자가 아니면 C101이다")
    fun `draw - count 검증`(body: String) {
        postDraw(event.id!!, body).statusCode(400).body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
    }

    @Test
    @DisplayName("본문 검증(C101)은 이벤트 조회보다 먼저다: 없는 이벤트에 count 0을 보내도 C101이다")
    fun `draw - 검증 순서`() {
        postDraw(MISSING_EVENT_ID, "{\"count\":0}")
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
    }

    @Test
    @DisplayName("경로의 eventId가 숫자가 아니면 C106이다")
    fun `draw - 경로 형식`() {
        RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON).body("{\"count\":1}")
            .`when`().post("/admin/api/v1/events/abc/entrants/draw")
            .then().statusCode(400).body("code", equalTo(CommonErrorCode.INVALID_PARAMETER_TYPE.code))
    }

    @Test
    @DisplayName("관리자 세션이 없으면 401 AD202이고 뽑지 않는다")
    fun `draw - 세션 없음`() {
        val drawLogs = LogCapture(DrawEventEntrantsUseCaseImpl::class.java).use { capture ->
            RestAssured.given().contentType(ContentType.JSON).body("{\"count\":1}")
                .`when`().post("/admin/api/v1/events/{eventId}/entrants/draw", event.id)
                .then().statusCode(401).body("code", equalTo(AdminErrorCode.UNAUTHORIZED.code))
            capture.messages(Level.INFO)
        }

        assertThat(drawLogs).isEmpty()
    }

    @Test
    @DisplayName("추첨에 쓰는 RandomGenerator 빈은 하나이고 SecureRandom이다")
    fun `RandomGenerator 빈`() {
        val beans = applicationContext.getBeansOfType(RandomGenerator::class.java)

        assertThat(beans).hasSize(1)
        assertThat(beans.values.single()).isInstanceOf(SecureRandom::class.java)
    }

    private fun draw(eventId: Long, count: Int): ValidatableResponse = postDraw(eventId, "{\"count\":$count}")

    private fun postDraw(eventId: Long, body: String): ValidatableResponse {
        return RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON).body(body)
            .`when`().post("/admin/api/v1/events/{eventId}/entrants/draw", eventId).then()
    }

    private fun putWinners(memberIds: List<String>, dryRun: Boolean): ValidatableResponse {
        return RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON)
            .body(mapOf("memberIds" to memberIds, "dryRun" to dryRun))
            .`when`().put("/admin/api/v1/events/{eventId}/winners", event.id).then()
    }

    private fun winnersOf(body: JsonPath): Map<String, String> {
        return body.getList<Map<String, String>>("data.winners")
            .associate { it.getValue("memberId") to it.getValue("nickname") }
    }

    private fun eligibleNicknames(): Map<String, String> = eligible.associate { it.memberId!! to it.nickname!! }

    private fun storedState(): Map<String, Any> {
        val counts = listOf("event_participation", "event_winner", "event_entry").associateWith { table ->
            val sql = "SELECT COUNT(*) FROM $table WHERE event_id = ?"
            jdbcTemplate.queryForObject(sql, Int::class.java, event.id)!!
        }
        val statusSql = "SELECT status FROM event WHERE id = ?"
        val status = jdbcTemplate.queryForObject(statusSql, String::class.java, event.id)!!
        return counts + ("event.status" to status)
    }

    private fun member(memberId: String): MemberJpaEntity {
        return createAndSaveMember(
            memberId = memberId,
            nickname = "닉$memberId",
            email = "$memberId@example.com",
            socialId = "$memberId-social"
        )
    }

    private fun enter(member: MemberJpaEntity): ValidatableResponse {
        return RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().post("/api/v1/events/{eventId}/entry", event.id).then()
    }

    private fun insertEntry(eventId: Long, memberPk: Long) {
        jdbcTemplate.update(
            "INSERT INTO event_entry (event_id, member_id, created_at, updated_at) VALUES (?, ?, NOW(6), NOW(6))",
            eventId,
            memberPk
        )
    }

    private fun endEvent(eventId: Long) {
        jdbcTemplate.update("UPDATE event SET expired_at = ? WHERE id = ?", KstTime.now(clock).minusDays(1), eventId)
    }

    private fun saveEvent(type: EventType, expiredAt: LocalDateTime): EventJpaEntity {
        return eventJpaRepository.save(
            EventJpaEntity(
                title = "${type.name} 추첨 이벤트",
                startedAt = KstTime.now(clock).minusDays(2),
                expiredAt = expiredAt,
                thumbnailUrl = "https://example.com/thumbnail.jpg",
                type = type,
                googleFormUrl = "https://forms.gle/abc123".takeIf { type == EventType.GOOGLE_FORM }
            )
        )
    }

    companion object {
        private const val MISSING_EVENT_ID = 999_999L
    }
}
