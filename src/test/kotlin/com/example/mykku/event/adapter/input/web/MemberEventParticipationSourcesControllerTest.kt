package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.util.KstTime
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Clock
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

@DisplayName("내가 참여한 이벤트 목록 - 출석·응모·당첨 기록을 합친 목록 통합 테스트")
class MemberEventParticipationSourcesControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var clock: Clock

    @BeforeEach
    fun separateEventIdsFromMemberPks() {
        repeat(SPACER_EVENT_COUNT) { saveInProgressEvent(EventType.GENERAL) }
    }

    @Test
    @DisplayName("출석만 한 회원의 목록에 그 출석체크 이벤트가 한 건, 진행 중이라 ACTIVE·PENDING으로 나온다")
    fun `출석만 한 회원`() {
        val member = member("attender")
        val event = saveInProgressEvent(EventType.ATTENDANCE)

        attend(event, member)

        assertThat(myEvents(member)).isEqualTo(onePage(item(event, status = "ACTIVE", winnerStatus = "PENDING")))
    }

    @Test
    @DisplayName("응모만 한 회원의 목록에 그 응모 이벤트가 한 건, 진행 중이라 ACTIVE·PENDING으로 나온다")
    fun `응모만 한 회원`() {
        val member = member("entrant")
        val event = saveInProgressEvent(EventType.ENTRY)

        enter(event, member)

        assertThat(myEvents(member)).isEqualTo(onePage(item(event, status = "ACTIVE", winnerStatus = "PENDING")))
    }

    @Test
    @DisplayName(
        "여러 날 출석한 이벤트는 한 건이고, 첫 출석이 아니라 마지막 출석 시각으로 다른 이벤트와 정렬되며 " +
            "꽉 찬 첫 쪽의 totalElements는 기록 5행이 아니라 이벤트 3개다"
    )
    fun `여러 날 출석`() {
        val member = member("attender")
        val attendedOnce = saveInProgressEvent(EventType.ATTENDANCE)
        val entered = saveInProgressEvent(EventType.ENTRY)
        val attendedThrice = saveInProgressEvent(EventType.ATTENDANCE)
        listOf(1L, 3L, 5L).forEach { insertAttendance(attendedThrice, member, day = it) }
        insertEntry(entered, member, day = 4)
        insertAttendance(attendedOnce, member, day = 2)

        val data = myEvents(member, size = 3)

        assertThat(idsOf(data)).containsExactly(attendedThrice.id, entered.id, attendedOnce.id)
        assertThat(data["totalElements"]).isEqualTo(3)
    }

    @Test
    @DisplayName("응모한 이벤트가 마감되면 EXPIRED·PENDING이고, 당첨자를 정하면 당첨자는 WON, 뽑히지 않은 응모자는 LOST다")
    fun `응모 뒤 마감과 당첨자 선정`() {
        val winner = member("winner")
        val loser = member("loser")
        val event = saveInProgressEvent(EventType.ENTRY)
        listOf(winner, loser).forEach { enter(event, it) }
        endEvent(event)
        val beforeSelection = listOf(winner, loser).map { rowsOf(it) }

        putWinners(event, winner)

        assertThat(beforeSelection).containsOnly(listOf(row(event, "EXPIRED", "PENDING")))
        assertThat(rowsOf(winner)).containsExactly(row(event, "WINNER_SELECTED", "WON"))
        assertThat(rowsOf(loser)).containsExactly(row(event, "WINNER_SELECTED", "LOST"))
    }

    @Test
    @DisplayName(
        "한 이벤트에 출석·응모·당첨 기록이 겹쳐도 한 건이고, 가장 늦은 기록이 출석·응모·당첨 중 무엇이든 " +
            "그 시각으로 정렬하며 totalElements는 기록 9행이 아니라 이벤트 4개다"
    )
    fun `기록이 겹친 이벤트`() {
        val member = member("overlap")
        val (latestByAttendance, latestByDesignation, latestByEntry, attendanceOnly) = saveOverlappingRecords(member)

        val first = myEvents(member, size = 2)
        val second = myEvents(member, page = 1, size = 2)

        assertThat(idsOf(first) + idsOf(second))
            .containsExactly(latestByEntry.id, latestByAttendance.id, latestByDesignation.id, attendanceOnly.id)
        assertThat(first["totalElements"]).isEqualTo(4)
    }

    @Test
    @DisplayName(
        "당첨자를 다시 정할 때 빠진 회원 중 응모 기록이 있는 회원은 목록에 LOST로 남고, " +
            "응모하지 않고 관리자 지정으로만 들어온 회원은 목록에서 사라진다"
    )
    fun `당첨자 재지정에서 빠진 회원`() {
        val kept = member("kept")
        val droppedEntrant = member("dropentrant")
        val droppedOutsider = member("dropoutsider")
        val event = saveInProgressEvent(EventType.ENTRY)
        listOf(kept, droppedEntrant).forEach { enter(event, it) }
        endEvent(event)
        putWinners(event, kept, droppedEntrant, droppedOutsider)
        val beforeReselection = listOf(kept, droppedEntrant, droppedOutsider).map { rowsOf(it) }

        putWinners(event, kept)

        assertThat(beforeReselection).containsOnly(listOf(row(event, "WINNER_SELECTED", "WON")))
        assertThat(rowsOf(kept)).containsExactly(row(event, "WINNER_SELECTED", "WON"))
        assertThat(rowsOf(droppedEntrant)).containsExactly(row(event, "WINNER_SELECTED", "LOST"))
        assertThat(myEvents(droppedOutsider)).isEqualTo(onePage())
    }

    @Test
    @DisplayName(
        "재지정에서 빠진 응모자의 그 이벤트 참여 시각은 당첨자로 지정된 시각에서 응모 시각으로 돌아가, " +
            "응모 뒤에 출석한 이벤트보다 뒤로 간다"
    )
    fun `재지정에서 빠진 응모자의 참여 시각`() {
        val kept = member("kept")
        val dropped = member("dropped")
        val (entered, attended) = saveEnteredThenAttended(dropped)
        putWinners(entered, kept, dropped)
        val beforeReselection = rowsOf(dropped)

        putWinners(entered, kept)

        assertThat(beforeReselection)
            .containsExactly(row(entered, "WINNER_SELECTED", "WON"), row(attended, "ACTIVE", "PENDING"))
        assertThat(rowsOf(dropped))
            .containsExactly(row(attended, "ACTIVE", "PENDING"), row(entered, "WINNER_SELECTED", "LOST"))
    }

    @Test
    @DisplayName("구글폼 링크만 조회한 회원의 목록은 비어 있고, 관리자가 당첨자로 정하면 WON으로 나온다")
    fun `구글폼 링크만 조회한 회원`() {
        val member = member("formuser")
        val event = saveInProgressEvent(EventType.GOOGLE_FORM)

        openGoogleForm(event, member)
        val afterOpen = myEvents(member)
        endEvent(event)
        putWinners(event, member)

        assertThat(afterOpen).isEqualTo(onePage())
        assertThat(rowsOf(member)).containsExactly(row(event, "WINNER_SELECTED", "WON"))
    }

    @Test
    @DisplayName("다른 회원의 출석·응모·당첨 기록은 내 목록과 totalElements에 들어가지 않는다")
    fun `다른 회원의 기록`() {
        val viewer = member("viewer")
        val other = member("other")
        val shared = saveInProgressEvent(EventType.ATTENDANCE)
        val othersAttendance = saveInProgressEvent(EventType.ATTENDANCE)
        val othersEntry = saveInProgressEvent(EventType.ENTRY)
        val othersDesignation = saveInProgressEvent(EventType.GENERAL)
        listOf(viewer, other).forEach { attend(shared, it) }
        attend(othersAttendance, other)
        enter(othersEntry, other)
        insertParticipation(othersDesignation, other, day = 1)

        assertThat(myEvents(viewer, size = 1))
            .isEqualTo(onePage(item(shared, status = "ACTIVE", winnerStatus = "PENDING"), size = 1))
        assertThat(idsOf(myEvents(other)))
            .containsExactlyInAnyOrder(shared.id, othersAttendance.id, othersEntry.id, othersDesignation.id)
    }

    @Test
    @DisplayName(
        "여러 기록에 걸친 이벤트 5개를 size 2로 나누면 참여 시각 최신순으로 page 0·1·2에 나뉘고, " +
            "totalElements는 기록 8행이 아니라 이벤트 5개이며, isLast는 page 0·1에서 false, " +
            "마지막 쪽(page 2)과 그 너머(page 3)에서 true다"
    )
    fun `여러 기록에 걸친 이벤트 페이징`() {
        val member = member("pager")
        val events = (1..5).map { saveInProgressEvent(EventType.ATTENDANCE) }
        listOf(1L, 9L).forEach { insertAttendance(events[0], member, day = it) }
        insertEntry(events[1], member, day = 3)
        insertParticipation(events[2], member, day = 7)
        insertEntry(events[2], member, day = 2)
        listOf(5L, 6L).forEach { insertAttendance(events[3], member, day = it) }
        insertParticipation(events[4], member, day = 4)

        assertPage(member, page = 0, expected = listOf(events[0], events[2]), isLast = false)
        assertPage(member, page = 1, expected = listOf(events[3], events[4]), isLast = false)
        assertPage(member, page = 2, expected = listOf(events[1]), isLast = true)
        assertPage(member, page = 3, expected = emptyList(), isLast = true)
    }

    @Test
    @DisplayName("탈퇴한 회원의 출석·응모·당첨 기록(member_id NULL)은 다른 회원의 목록과 totalElements에 섞이지 않는다")
    fun `탈퇴한 회원의 기록`() {
        val viewer = member("viewer")
        val leaver = member("leaver")
        val shared = saveInProgressEvent(EventType.ATTENDANCE)
        val leaversEntry = saveInProgressEvent(EventType.ENTRY)
        val leaversDesignation = saveInProgressEvent(EventType.GENERAL)
        listOf(viewer, leaver).forEach { attend(shared, it) }
        enter(leaversEntry, leaver)
        insertParticipation(leaversDesignation, leaver, day = 1)

        withdraw(leaver)

        assertThat(memberlessRowCount()).isEqualTo(3)
        assertThat(myEvents(viewer, size = 1))
            .isEqualTo(onePage(item(shared, status = "ACTIVE", winnerStatus = "PENDING"), size = 1))
    }

    @Test
    @DisplayName("참여 시각이 같으면 기록 종류와 관계없이 이벤트 ID 오름차순이고, size 2로 나눠도 중복·누락이 없다")
    fun `참여 시각 동률`() {
        val member = member("tie")
        val events = (1..4).map { saveInProgressEvent(EventType.ATTENDANCE) }
        insertEntry(events[2], member, day = 1)
        insertAttendance(events[3], member, day = 2)
        insertParticipation(events[0], member, day = 1)
        insertAttendance(events[1], member, day = 1)

        val pages = listOf(0, 1).flatMap { idsOf(myEvents(member, page = it, size = 2)) }

        assertThat(pages).containsExactly(events[3].id, events[0].id, events[1].id, events[2].id)
    }

    private fun saveInProgressEvent(type: EventType): EventJpaEntity {
        val now = KstTime.now(clock).truncatedTo(ChronoUnit.SECONDS)
        return eventJpaRepository.save(
            EventJpaEntity(
                title = "${type.name} 이벤트",
                startedAt = now.minusDays(2),
                expiredAt = now.plusDays(1),
                thumbnailUrl = "https://example.com/${type.name.lowercase()}.jpg",
                type = type,
                googleFormUrl = FORM_URL.takeIf { type == EventType.GOOGLE_FORM }
            )
        )
    }

    private fun saveOverlappingRecords(member: MemberJpaEntity): List<EventJpaEntity> {
        val events = (1..4).map { saveInProgressEvent(EventType.ATTENDANCE) }
        insertParticipation(events[0], member, day = 1)
        insertAttendance(events[0], member, day = 8)
        insertParticipation(events[1], member, day = 7)
        insertEntry(events[1], member, day = 4)
        insertAttendance(events[1], member, day = 5)
        insertEntry(events[2], member, day = 9)
        insertParticipation(events[2], member, day = 2)
        insertAttendance(events[2], member, day = 3)
        insertAttendance(events[3], member, day = 6)
        return events
    }

    private fun saveEnteredThenAttended(member: MemberJpaEntity): Pair<EventJpaEntity, EventJpaEntity> {
        val entered = saveInProgressEvent(EventType.ENTRY)
        val attended = saveInProgressEvent(EventType.ATTENDANCE)
        insertEntry(entered, member, day = 1)
        insertAttendance(attended, member, day = 5)
        endEvent(entered)
        return entered to attended
    }

    private fun endEvent(event: EventJpaEntity) {
        jdbcTemplate.update("UPDATE event SET expired_at = ? WHERE id = ?", KstTime.now(clock).minusDays(1), event.id)
    }

    private fun member(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = "$memberId-social")

    private fun attend(event: EventJpaEntity, member: MemberJpaEntity) {
        RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().post("/api/v1/events/{eventId}/attendance", event.id)
            .then().statusCode(200)
    }

    private fun enter(event: EventJpaEntity, member: MemberJpaEntity) {
        RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().post("/api/v1/events/{eventId}/entry", event.id)
            .then().statusCode(200)
    }

    private fun openGoogleForm(event: EventJpaEntity, member: MemberJpaEntity) {
        RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().get("/api/v1/events/{eventId}/google-form", event.id)
            .then().statusCode(200)
    }

    private fun putWinners(event: EventJpaEntity, vararg members: MemberJpaEntity) {
        RestAssured.given().sessionId(getAdminSessionId()).contentType(ContentType.JSON)
            .body(mapOf("memberIds" to members.map { it.memberId }, "dryRun" to false))
            .`when`().put("/admin/api/v1/events/{eventId}/winners", event.id)
            .then().statusCode(200)
    }

    private fun insertAttendance(event: EventJpaEntity, member: MemberJpaEntity, day: Long) {
        val createdAt = participatedAt(day)
        jdbcTemplate.update(
            "INSERT INTO event_attendance (event_id, member_id, attendance_date, created_at, updated_at) " +
                "VALUES (?, ?, ?, ?, ?)",
            event.id, member.id, createdAt.toLocalDate(), createdAt, createdAt
        )
    }

    private fun insertEntry(event: EventJpaEntity, member: MemberJpaEntity, day: Long) {
        insertMemberRow("event_entry", event, member, day)
    }

    private fun insertParticipation(event: EventJpaEntity, member: MemberJpaEntity, day: Long) {
        insertMemberRow("event_participation", event, member, day)
    }

    private fun insertMemberRow(table: String, event: EventJpaEntity, member: MemberJpaEntity, day: Long) {
        val createdAt = participatedAt(day)
        jdbcTemplate.update(
            "INSERT INTO $table (event_id, member_id, created_at, updated_at) VALUES (?, ?, ?, ?)",
            event.id, member.id, createdAt, createdAt
        )
    }

    private fun participatedAt(day: Long): LocalDateTime = BASE_TIME.plusDays(day)

    private fun memberlessRowCount(): Int = listOf("event_attendance", "event_entry", "event_participation").sumOf {
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM $it WHERE member_id IS NULL", Int::class.java)!!
    }

    private fun myEvents(member: MemberJpaEntity, page: Int = 0, size: Int = 20): Map<String, Any?> =
        RestAssured.given().headers(createAuthHeaders(member.id))
            .queryParam("page", page)
            .queryParam("size", size)
            .`when`().get("/api/v1/members/me/events")
            .then().statusCode(200)
            .extract().jsonPath().getMap("data")

    private fun assertPage(member: MemberJpaEntity, page: Int, expected: List<EventJpaEntity>, isLast: Boolean) {
        val data = myEvents(member, page = page, size = 2)

        assertThat(idsOf(data)).containsExactlyElementsOf(expected.map { it.id })
        assertThat(data - "content").isEqualTo(
            mapOf("page" to page, "size" to 2, "totalElements" to 5, "totalPages" to 3, "isLast" to isLast)
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun contentOf(data: Map<String, Any?>): List<Map<String, Any?>> = data["content"] as List<Map<String, Any?>>

    private fun idsOf(data: Map<String, Any?>): List<Long> = contentOf(data).map { (it["id"] as Number).toLong() }

    private fun rowsOf(member: MemberJpaEntity): List<Row> = contentOf(myEvents(member)).map {
        Row((it["id"] as Number).toLong(), it["status"] as String, it["winnerStatus"] as String)
    }

    private fun row(event: EventJpaEntity, status: String, winnerStatus: String) = Row(event.id!!, status, winnerStatus)

    private fun item(event: EventJpaEntity, status: String, winnerStatus: String): Map<String, Any?> = mapOf(
        "id" to event.id!!.toInt(),
        "title" to event.title,
        "startedAt" to RESPONSE_TIME.format(event.startedAt),
        "expiredAt" to RESPONSE_TIME.format(event.expiredAt),
        "status" to status,
        "thumbnailUrl" to event.thumbnailUrl,
        "winnerStatus" to winnerStatus
    )

    private fun onePage(vararg items: Map<String, Any?>, size: Int = 20): Map<String, Any?> = mapOf(
        "content" to items.toList(),
        "page" to 0,
        "size" to size,
        "totalElements" to items.size,
        "totalPages" to if (items.isEmpty()) 0 else 1,
        "isLast" to true
    )

    private data class Row(val id: Long, val status: String, val winnerStatus: String)

    private companion object {
        const val SPACER_EVENT_COUNT = 10
        const val FORM_URL = "https://docs.google.com/forms/d/e/1FAIpQLSc_example/viewform"
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0, 0, 123_456_000)
        val RESPONSE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
    }
}
