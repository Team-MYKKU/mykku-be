package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.util.KstTime
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.exception.MemberErrorCode
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Clock
import java.time.LocalDateTime

@DisplayName("EventEntryController 통합 테스트")
class EventEntryControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var clock: Clock

    @BeforeEach
    fun separateMemberIdsFromEventIds() {
        createAndSaveMember(memberId = "idspacer", email = "idspacer@example.com", socialId = "idspacer-social")
    }

    @Test
    @DisplayName("첫 응모는 200이고 응모한 뒤의 상태(응모함, 응모 불가)를 공통 상태 응답으로 주며 기록은 1행이다")
    fun `첫 응모`() {
        val member = entrant()
        val event = saveEvent()

        val response = enter(event.id!!, member)

        response.statusCode(200).body("message", equalTo("응모를 완료했습니다."))
        assertThat(dataOf(response)).isEqualTo(entryStatus(event, isInProgress = true, entered = true))
        assertThat(storedEntrants(event)).containsExactly(member.id)
    }

    @Test
    @DisplayName("두 번째 응모는 409 EV301이고 기록은 하나뿐이다")
    fun `두 번째 응모`() {
        val member = entrant()
        val event = saveEvent()

        val first = enter(event.id!!, member)
        val second = enter(event.id!!, member)

        first.statusCode(200)
        second.statusCode(409).body("code", equalTo(EventErrorCode.ALREADY_PARTICIPATED.code))
        assertThat(storedEntrants(event)).containsExactly(member.id)
    }

    @Test
    @DisplayName("내 이벤트 상태는 응모 전에는 응모 가능, 응모 뒤에는 응모 응답과 같은 상태를 준다")
    fun `응모 전후의 내 이벤트 상태`() {
        val member = entrant()
        val event = saveEvent()

        val before = dataOf(myStatus(event.id!!, member))
        val entered = dataOf(enter(event.id!!, member))
        val after = dataOf(myStatus(event.id!!, member))

        assertThat(before).isEqualTo(entryStatus(event, isInProgress = true, entered = false))
        assertThat(after).isEqualTo(entered).isEqualTo(entryStatus(event, isInProgress = true, entered = true))
    }

    @Test
    @DisplayName("다른 회원의 응모는 내 응모로 세지 않고, 나는 그 뒤에도 응모할 수 있다")
    fun `다른 회원의 응모`() {
        val member = entrant()
        val other = createAndSaveMember(memberId = "other", email = "other@example.com", socialId = "other-social")
        val event = saveEvent()
        enter(event.id!!, other).statusCode(200)

        val mine = dataOf(myStatus(event.id!!, member))

        assertThat(mine).isEqualTo(entryStatus(event, isInProgress = true, entered = false))
        enter(event.id!!, member).statusCode(200)
        assertThat(storedEntrants(event)).containsExactlyInAnyOrder(other.id, member.id)
    }

    @Test
    @DisplayName("토큰이 없으면 401 AU201이고 기록하지 않는다")
    fun `토큰 없음`() {
        val event = saveEvent()

        enter(event.id!!, null).statusCode(401).body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))

        assertThat(storedEntrants(event)).isEmpty()
    }

    @Test
    @DisplayName("없는 이벤트는 404 EV001, 숫자가 아닌 이벤트 ID는 400 C106이다")
    fun `없는 이벤트와 형식 오류`() {
        val member = entrant()

        enter(999999L, member).statusCode(404).body("code", equalTo(EventErrorCode.EVENT_NOT_FOUND.code))
        enter("abc", member).statusCode(400).body("code", equalTo(CommonErrorCode.INVALID_PARAMETER_TYPE.code))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(value = EventType::class, names = ["ENTRY"], mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("응모가 아닌 이벤트(JPA로 저장한 유형 포함)는 400 EV108이고 기록하지 않는다")
    fun `유형 불일치`(type: EventType) {
        val event = saveEvent(type)

        enter(event.id!!, entrant()).statusCode(400).body("code", equalTo(EventErrorCode.EVENT_TYPE_MISMATCH.code))

        assertThat(storedEntrants(event)).isEmpty()
    }

    @ParameterizedTest(name = "{displayName} [시작 {0}일, 종료 {1}일]")
    @CsvSource("1, 8", "-8, -1")
    @DisplayName("시작 전이거나 종료된 이벤트는 400 EV102이고 기록하지 않는다")
    fun `기간 밖`(startOffsetDays: Long, endOffsetDays: Long) {
        val now = KstTime.now(clock)
        val event = saveEventBetween(now.plusDays(startOffsetDays), now.plusDays(endOffsetDays))

        enter(event.id!!, entrant()).statusCode(400).body("code", equalTo(EventErrorCode.EVENT_NOT_ACTIVE.code))

        assertThat(storedEntrants(event)).isEmpty()
    }

    @Test
    @DisplayName("아이디가 없는 소셜 회원과 프로필을 설정하지 않은 이메일 회원은 403 MB201이고 기록하지 않는다")
    fun `프로필 미완성`() {
        val event = saveEvent()
        val socialWithoutId = createAndSaveMember(memberId = null, email = "noid@example.com", socialId = "noid-social")
        val emailMember = createAndSaveEmailMember(email = "email@example.com", password = "encoded-password")

        listOf(socialWithoutId, emailMember).forEach {
            enter(event.id!!, it).statusCode(403).body("code", equalTo(MemberErrorCode.PROFILE_NOT_COMPLETED.code))
        }

        assertThat(storedEntrants(event)).isEmpty()
    }

    @Test
    @DisplayName("응모만 한 이벤트도 내가 참여한 이벤트 목록에 ACTIVE·PENDING으로 한 건 나오고, 상세의 당첨 여부는 그대로 false다")
    fun `응모와 기존 이벤트 API`() {
        val member = entrant()
        val event = saveEvent()
        enter(event.id!!, member).statusCode(200)

        RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().get("/api/v1/members/me/events")
            .then().statusCode(200).body("data.totalElements", equalTo(1))
            .body("data.content.id", contains(event.id!!.toInt()))
            .body("data.content.status", contains("ACTIVE"))
            .body("data.content.winnerStatus", contains("PENDING"))
        RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().get("/api/v1/events/{eventId}", event.id)
            .then().statusCode(200).body("data.isWinner", equalTo(false))
    }

    private fun enter(eventId: Any, member: MemberJpaEntity?): ValidatableResponse {
        assertThat(eventId).describedAs("이벤트 id와 회원 PK가 같으면 뒤바뀐 인자를 잡지 못한다").isNotEqualTo(member?.id)
        val request = RestAssured.given()
        member?.let { request.headers(createAuthHeaders(it.id)) }
        return request.`when`().post("/api/v1/events/{eventId}/entry", eventId).then()
    }

    private fun myStatus(eventId: Long, member: MemberJpaEntity): ValidatableResponse {
        return RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().get("/api/v1/events/{eventId}/my-status", eventId)
            .then()
    }

    private fun entrant(): MemberJpaEntity {
        return createAndSaveMember(memberId = "entrant", email = "entrant@example.com", socialId = "entrant-social")
    }

    private fun saveEvent(type: EventType = EventType.ENTRY): EventJpaEntity {
        val now = KstTime.now(clock)
        return saveEventBetween(now.minusDays(1), now.plusDays(1), type)
    }

    private fun saveEventBetween(
        startedAt: LocalDateTime,
        expiredAt: LocalDateTime,
        type: EventType = EventType.ENTRY
    ): EventJpaEntity {
        return eventJpaRepository.save(
            EventJpaEntity(
                title = "${type.name} 이벤트",
                startedAt = startedAt,
                expiredAt = expiredAt,
                thumbnailUrl = "https://example.com/thumbnail.jpg",
                type = type,
                googleFormUrl = FORM_URL.takeIf { type == EventType.GOOGLE_FORM }
            )
        )
    }

    private fun storedEntrants(event: EventJpaEntity): List<Long?> {
        return jdbcTemplate.query(
            "SELECT member_id FROM event_entry WHERE event_id = ? ORDER BY id",
            { rs, _ -> rs.getObject("member_id", MEMBER_PK_TYPE) },
            event.id
        )
    }

    private fun dataOf(response: ValidatableResponse): Map<String, Any?> {
        return response.statusCode(200).extract().jsonPath().getMap("data")
    }

    private fun entryStatus(event: EventJpaEntity, isInProgress: Boolean, entered: Boolean): Map<String, Any?> {
        return mapOf(
            "eventId" to event.id!!.toInt(),
            "type" to "ENTRY",
            "isInProgress" to isInProgress,
            "attendance" to null,
            "entry" to mapOf("hasEntered" to entered, "isEnterable" to (isInProgress && !entered))
        )
    }

    companion object {
        private const val FORM_URL = "https://docs.google.com/forms/d/e/1FAIpQLSc_example/viewform"
        private val MEMBER_PK_TYPE = Long::class.javaObjectType
    }
}
