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
import com.example.mykku.util.KstDayGuard
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("MyEventStatusController 통합 테스트")
class MyEventStatusControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var clock: Clock

    private val day: KstDayGuard by lazy { KstDayGuard(clock) }

    @BeforeEach
    fun separateMemberIdsFromEventIds() {
        (1..2).forEach {
            createAndSaveMember(memberId = "idspacer$it", email = "s$it@example.com", socialId = "s$it-social")
        }
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(value = EventType::class, names = ["GENERAL", "GOOGLE_FORM"])
    @DisplayName("일반·구글폼 이벤트는 200이고 출석·응모 상태가 모두 null이다")
    fun `출석·응모가 없는 유형`(type: EventType) {
        val event = saveEvent(day.today(), type)

        val response = myStatus(event.id!!, viewer())

        response.statusCode(200).body("message", equalTo("내 이벤트 상태를 성공적으로 조회했습니다."))
        assertThat(dataOf(response)).isEqualTo(
            mapOf(
                "eventId" to event.id!!.toInt(),
                "type" to type.name,
                "isInProgress" to true,
                "attendance" to null,
                "entry" to null
            )
        )
    }

    @Test
    @DisplayName("출석체크 이벤트는 출석 전에는 어제까지 이어진 연속과 출석 가능을, 출석 뒤에는 출석 응답과 같은 상태를 준다")
    fun `출석 전후`() {
        val member = viewer()
        val today = day.today()
        val event = saveAttendanceEvent(today)
        insertAttendances(event, member, today.minusDays(2), today.minusDays(1))

        val before = dataOf(myStatus(event.id!!, member))
        val attended = dataOf(attend(event.id!!, member))
        val after = dataOf(myStatus(event.id!!, member))

        day.assumeStillToday(today)
        assertThat(before).isEqualTo(attendanceStatus(event, today, attendedToday = false, total = 2, consecutive = 2))
        assertThat(after).isEqualTo(attendanceStatus(event, today, attendedToday = true, total = 3, consecutive = 3))
        assertThat(after).isEqualTo(attended)
    }

    @Test
    @DisplayName("다른 회원의 출석은 세지 않고, 조회만으로는 출석을 기록하지 않는다")
    fun `내 출석만 센다`() {
        val member = viewer()
        val other = createAndSaveMember(memberId = "other", email = "other@example.com", socialId = "other-social")
        val today = day.today()
        val event = saveAttendanceEvent(today)
        insertAttendances(event, other, today.minusDays(1), today)

        val data = dataOf(myStatus(event.id!!, member))

        day.assumeStillToday(today)
        assertThat(data).isEqualTo(attendanceStatus(event, today, attendedToday = false, total = 0, consecutive = 0))
        assertThat(attendanceCountOf(event)).isEqualTo(2)
    }

    @Test
    @DisplayName("종료된 출석체크 이벤트는 진행 중이 아니고, 마지막 날까지 이어진 연속과 기간 안 총 일수를 준다")
    fun `종료 뒤`() {
        val member = viewer()
        val today = day.today()
        val event = saveEventBetween(today.minusDays(7).atStartOfDay(), today.atStartOfDay())
        insertAttendances(event, member, today.minusDays(5), today.minusDays(2), today.minusDays(1))

        val data = dataOf(myStatus(event.id!!, member))

        day.assumeStillToday(today)
        assertThat(data["isInProgress"]).isEqualTo(false)
        assertThat(data["attendance"]).isEqualTo(
            attendance(today, today.minusDays(7), today.minusDays(1), attendedToday = false, attendable = false, 3, 2)
        )
    }

    @Test
    @DisplayName("시작 전 출석체크 이벤트는 진행 중이 아니고 출석할 수 없으며 일수는 0이다")
    fun `시작 전`() {
        val today = day.today()
        val event = saveEventBetween(today.plusDays(1).atStartOfDay(), today.plusDays(8).atStartOfDay())

        val data = dataOf(myStatus(event.id!!, viewer()))

        day.assumeStillToday(today)
        assertThat(data["isInProgress"]).isEqualTo(false)
        assertThat(data["attendance"]).isEqualTo(
            attendance(today, today.plusDays(1), today.plusDays(7), attendedToday = false, attendable = false, 0, 0)
        )
    }

    @Test
    @DisplayName("시작과 종료가 같은 출석체크 이벤트는 기간 날짜가 null이다")
    fun `빈 기간`() {
        val today = day.today()
        val instant = today.atTime(10, 0)
        val event = saveEventBetween(instant, instant)

        val data = dataOf(myStatus(event.id!!, viewer()))

        day.assumeStillToday(today)
        assertThat(data["isInProgress"]).isEqualTo(false)
        assertThat(data["attendance"])
            .isEqualTo(attendance(today, null, null, attendedToday = false, attendable = false, 0, 0))
    }

    @Test
    @DisplayName("JPA로 저장한 응모 이벤트는 응모 기록 없이 hasEntered=false이고 isEnterable은 진행 여부를 따른다")
    fun `응모 유형`() {
        val member = viewer()
        val now = KstTime.now(clock)
        val inProgress = saveEventBetween(now.minusDays(1), now.plusDays(1), EventType.ENTRY)
        val ended = saveEventBetween(now.minusDays(2), now.minusDays(1), EventType.ENTRY)

        assertThat(dataOf(myStatus(inProgress.id!!, member))).isEqualTo(entryStatus(inProgress, isInProgress = true))
        assertThat(dataOf(myStatus(ended.id!!, member))).isEqualTo(entryStatus(ended, isInProgress = false))
    }

    @Test
    @DisplayName("응모 기록이 있는 응모 이벤트는 hasEntered=true, isEnterable=false이고, 다른 회원의 응모는 내 응모로 세지 않는다")
    fun `응모 기록이 있는 응모 유형`() {
        val other = createAndSaveMember(memberId = "other", email = "other@example.com", socialId = "other-social")
        val member = viewer()
        val now = KstTime.now(clock)
        val entered = saveEventBetween(now.minusDays(1), now.plusDays(1), EventType.ENTRY)
        val enteredEnded = saveEventBetween(now.minusDays(2), now.minusDays(1), EventType.ENTRY)
        val othersOnly = saveEventBetween(now.minusDays(1), now.plusDays(1), EventType.ENTRY)
        listOf(entered, enteredEnded).forEach { insertEntry(it, member) }
        insertEntry(othersOnly, other)

        assertThat(dataOf(myStatus(entered.id!!, member))).isEqualTo(entryStatus(entered, true, hasEntered = true))
        assertThat(dataOf(myStatus(enteredEnded.id!!, member))).isEqualTo(entryStatus(enteredEnded, false, true))
        assertThat(dataOf(myStatus(othersOnly.id!!, member))).isEqualTo(entryStatus(othersOnly, isInProgress = true))
    }

    @Test
    @DisplayName("아이디가 없는 소셜 회원과 프로필을 설정하지 않은 이메일 회원도 조회할 수 있다(조회는 프로필을 보지 않는다)")
    fun `프로필 미완성 회원`() {
        val today = day.today()
        val event = saveAttendanceEvent(today)
        val socialWithoutId = createAndSaveMember(memberId = null, email = "noid@example.com", socialId = "noid-social")
        val emailMember = createAndSaveEmailMember(email = "email@example.com", password = "encoded-password")

        val responses = listOf(socialWithoutId, emailMember).map { dataOf(myStatus(event.id!!, it)) }

        day.assumeStillToday(today)
        responses.forEach {
            assertThat(it).isEqualTo(attendanceStatus(event, today, attendedToday = false, total = 0, consecutive = 0))
        }
    }

    @Test
    @DisplayName("토큰이 없으면 401 AU201, 없는 이벤트는 404 EV001, 숫자가 아닌 이벤트 ID는 400 C106이다")
    fun `인증과 경로 오류`() {
        val event = saveAttendanceEvent(day.today())
        val member = viewer()

        myStatus(event.id!!, null).statusCode(401).body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
        myStatus(999999L, member).statusCode(404).body("code", equalTo(EventErrorCode.EVENT_NOT_FOUND.code))
        myStatus("abc", member).statusCode(400).body("code", equalTo(CommonErrorCode.INVALID_PARAMETER_TYPE.code))
    }

    private fun myStatus(eventId: Any, member: MemberJpaEntity?): ValidatableResponse {
        assertThat(eventId).describedAs("이벤트 id와 회원 PK가 같으면 뒤바뀐 인자를 잡지 못한다").isNotEqualTo(member?.id)
        val request = RestAssured.given()
        member?.let { request.headers(createAuthHeaders(it.id)) }
        return request.`when`().get("/api/v1/events/{eventId}/my-status", eventId).then()
    }

    private fun attend(eventId: Long, member: MemberJpaEntity): ValidatableResponse {
        return RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().post("/api/v1/events/{eventId}/attendance", eventId)
            .then().statusCode(200)
    }

    private fun viewer(): MemberJpaEntity {
        return createAndSaveMember(memberId = "viewer", email = "viewer@example.com", socialId = "viewer-social")
    }

    private fun saveAttendanceEvent(today: LocalDate): EventJpaEntity = saveEvent(today, EventType.ATTENDANCE)

    private fun saveEvent(today: LocalDate, type: EventType): EventJpaEntity {
        return saveEventBetween(today.minusDays(3).atStartOfDay(), today.plusDays(4).atStartOfDay(), type)
    }

    private fun saveEventBetween(
        startedAt: LocalDateTime,
        expiredAt: LocalDateTime,
        type: EventType = EventType.ATTENDANCE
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

    private fun insertAttendances(event: EventJpaEntity, member: MemberJpaEntity, vararg dates: LocalDate) {
        dates.forEach {
            jdbcTemplate.update(
                "INSERT INTO event_attendance (event_id, member_id, attendance_date, created_at, updated_at) " +
                    "VALUES (?, ?, ?, NOW(6), NOW(6))",
                event.id,
                member.id,
                it
            )
        }
    }

    private fun insertEntry(event: EventJpaEntity, member: MemberJpaEntity) {
        jdbcTemplate.update(
            "INSERT INTO event_entry (event_id, member_id, created_at, updated_at) VALUES (?, ?, NOW(6), NOW(6))",
            event.id,
            member.id
        )
    }

    private fun attendanceCountOf(event: EventJpaEntity): Int {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM event_attendance WHERE event_id = ?",
            Int::class.java,
            event.id
        )!!
    }

    private fun dataOf(response: ValidatableResponse): Map<String, Any?> {
        return response.statusCode(200).extract().jsonPath().getMap("data")
    }

    private fun attendanceStatus(
        event: EventJpaEntity,
        today: LocalDate,
        attendedToday: Boolean,
        total: Int,
        consecutive: Int
    ): Map<String, Any?> {
        return mapOf(
            "eventId" to event.id!!.toInt(),
            "type" to "ATTENDANCE",
            "isInProgress" to true,
            "attendance" to attendance(
                today,
                today.minusDays(3),
                today.plusDays(3),
                attendedToday,
                !attendedToday,
                total,
                consecutive
            ),
            "entry" to null
        )
    }

    private fun attendance(
        today: LocalDate,
        periodStartDate: LocalDate?,
        periodEndDate: LocalDate?,
        attendedToday: Boolean,
        attendable: Boolean,
        total: Int,
        consecutive: Int
    ): Map<String, Any?> {
        return mapOf(
            "today" to today.toString(),
            "periodStartDate" to periodStartDate?.toString(),
            "periodEndDate" to periodEndDate?.toString(),
            "hasAttendedToday" to attendedToday,
            "isAttendable" to attendable,
            "totalAttendanceDays" to total,
            "consecutiveAttendanceDays" to consecutive
        )
    }

    private fun entryStatus(
        event: EventJpaEntity,
        isInProgress: Boolean,
        hasEntered: Boolean = false
    ): Map<String, Any?> {
        return mapOf(
            "eventId" to event.id!!.toInt(),
            "type" to "ENTRY",
            "isInProgress" to isInProgress,
            "attendance" to null,
            "entry" to mapOf("hasEntered" to hasEntered, "isEnterable" to (isInProgress && !hasEntered))
        )
    }

    companion object {
        private const val FORM_URL = "https://docs.google.com/forms/d/e/1FAIpQLSc_example/viewform"
    }
}
