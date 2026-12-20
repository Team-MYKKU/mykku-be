package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.service.AdminEventService
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.endsWith
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("AdminEventViewController 통합 테스트")
class AdminEventViewControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("status를 생략하면 전체 탭이 활성화되고 모든 이벤트가 보인다")
    fun `listPage - 기본 ALL`() {
        val adminSessionId = getAdminSessionId()
        createAndSaveEvent(title = "종료된 이벤트", expiredAt = LocalDateTime.now().minusDays(1))
        createAndSaveEvent(title = "진행중 이벤트", expiredAt = LocalDateTime.now().plusDays(7))

        RestAssured.given()
            .sessionId(adminSessionId)
            .`when`()
            .get("/admin/event")
            .then()
            .statusCode(200)
            .body(containsString("종료된 이벤트"))
            .body(containsString("진행중 이벤트"))
            .body(containsString(activeTab("ALL")))
            .body(not(containsString(activeTab("ACTIVE"))))
            .body(containsString("class=\"badge badge-active\""))
            .body(containsString("class=\"badge badge-expired\""))
    }

    @Test
    @DisplayName("PENDING_SELECTION 필터는 종료됐고 선정하지 않은 이벤트만 보여 준다")
    fun `listPage - 선정 대기 필터`() {
        val adminSessionId = getAdminSessionId()
        val past = LocalDateTime.now().minusDays(1)
        createAndSaveEvent(title = "선정 대기 이벤트", expiredAt = past)
        createAndSaveEvent(title = "선정 완료 이벤트", expiredAt = past, status = EventStatusType.WINNER_SELECTED)
        createAndSaveEvent(title = "진행중 이벤트", expiredAt = LocalDateTime.now().plusDays(7))

        RestAssured.given()
            .sessionId(adminSessionId)
            .queryParam("status", "PENDING_SELECTION")
            .`when`()
            .get("/admin/event")
            .then()
            .statusCode(200)
            .body(containsString("선정 대기 이벤트"))
            .body(not(containsString("선정 완료 이벤트")))
            .body(not(containsString("진행중 이벤트")))
            .body(containsString(activeTab("PENDING_SELECTION")))
            .body(containsString("class=\"badge badge-expired\""))
    }

    @Test
    @DisplayName("WINNER_SELECTED 필터는 선정 완료 이벤트만 보여 준다")
    fun `listPage - 선정 완료 필터`() {
        val adminSessionId = getAdminSessionId()
        val past = LocalDateTime.now().minusDays(1)
        createAndSaveEvent(title = "선정 완료 이벤트", expiredAt = past, status = EventStatusType.WINNER_SELECTED)
        createAndSaveEvent(title = "선정 대기 이벤트", expiredAt = past)

        RestAssured.given()
            .sessionId(adminSessionId)
            .queryParam("status", "WINNER_SELECTED")
            .`when`()
            .get("/admin/event")
            .then()
            .statusCode(200)
            .body(containsString("선정 완료 이벤트"))
            .body(not(containsString("선정 대기 이벤트")))
            .body(containsString("class=\"badge badge-winner-selected\""))
            .body(not(containsString("class=\"badge badge-expired\"")))
    }

    @Test
    @DisplayName("ACTIVE 필터에서 시작 전 이벤트는 예정, 시작된 이벤트는 진행중 배지로 보인다")
    fun `listPage - 시작 전이면 예정 배지`() {
        val adminSessionId = getAdminSessionId()
        createAndSaveEvent(
            title = "예정 이벤트",
            startedAt = LocalDateTime.now().plusDays(1),
            expiredAt = LocalDateTime.now().plusDays(7)
        )
        createAndSaveEvent(title = "시작된 이벤트", expiredAt = LocalDateTime.now().plusDays(7))

        RestAssured.given()
            .sessionId(adminSessionId)
            .queryParam("status", "ACTIVE")
            .`when`()
            .get("/admin/event")
            .then()
            .statusCode(200)
            .body(containsString("class=\"badge badge-upcoming\">예정</span>"))
            .body(containsString("class=\"badge badge-active\">진행중</span>"))
    }

    @Test
    @DisplayName("페이지 링크는 현재 status를 유지한다")
    fun `listPage - 페이지 링크 status 유지`() {
        val adminSessionId = getAdminSessionId()
        repeat(21) { index ->
            createAndSaveEvent(title = "종료 이벤트 $index", expiredAt = LocalDateTime.now().minusDays(1))
        }

        RestAssured.given()
            .sessionId(adminSessionId)
            .queryParam("status", "PENDING_SELECTION")
            .`when`()
            .get("/admin/event")
            .then()
            .statusCode(200)
            .body(containsString("page=1&amp;status=PENDING_SELECTION"))
    }

    @Test
    @DisplayName("세션 없이 접근하면 로그인으로 리다이렉트된다")
    fun `listPage - 미인증이면 302`() {
        RestAssured.given()
            .redirects().follow(false)
            .`when`()
            .get("/admin/event")
            .then()
            .statusCode(302)
            .header("Location", endsWith("/admin/login"))
    }

    @Test
    @DisplayName("목록의 각 행에 당첨자 화면 링크가 있다")
    fun `listPage - 당첨자 링크`() {
        val adminSessionId = getAdminSessionId()
        val event = createAndSaveEvent(title = "링크 이벤트", expiredAt = LocalDateTime.now().minusDays(1))

        getPage(adminSessionId, "/admin/event")
            .statusCode(200)
            .body(containsString("href=\"/admin/event/${event.id}/winners\""))
    }

    @Test
    @DisplayName("목록의 삭제 버튼에 참여·당첨 건수를 싣는다")
    fun `listPage - 삭제 확인용 건수`() {
        val adminSessionId = getAdminSessionId()
        createAndSaveMember(memberId = "memberA", email = "a@example.com", socialId = "a1")
        val event = createAndSaveEvent(title = "건수 이벤트", expiredAt = LocalDateTime.now().minusDays(1))
        putWinners(adminSessionId, event.id!!, listOf("memberA"))

        getPage(adminSessionId, "/admin/event")
            .statusCode(200)
            .body(containsString("data-id=\"${event.id}\""))
            .body(containsString("data-participation-count=\"1\""))
            .body(containsString("data-winner-count=\"1\""))
    }

    @Test
    @DisplayName("목록의 삭제 버튼에 이벤트별 출석 기록 수를 싣고, 출석이 없으면 0이다")
    fun `listPage - 삭제 확인용 출석 건수`() {
        val member = createAndSaveMember(memberId = "memberA", email = "a@example.com", socialId = "a1")
        val attended = createAndSaveEvent(title = "출석 이벤트", expiredAt = LocalDateTime.now().plusDays(7))
        val notAttended = createAndSaveEvent(title = "출석 없는 이벤트", expiredAt = LocalDateTime.now().plusDays(7))
        insertAttendance(attended.id!!, member.id, "2026-12-01")
        insertAttendance(attended.id!!, member.id, "2026-12-02")

        val html = getPage(getAdminSessionId(), "/admin/event")
            .statusCode(200)
            .body(containsString("button.dataset.attendanceCount"))
            .extract()
            .asString()

        assertThat(deleteButtonOf(html, attended.id!!)).contains("data-attendance-count=\"2\"")
        assertThat(deleteButtonOf(html, notAttended.id!!)).contains("data-attendance-count=\"0\"")
    }

    @Test
    @DisplayName("목록의 삭제 버튼에 이벤트별 응모 기록 수를 싣고, 응모가 없으면 0이다")
    fun `listPage - 삭제 확인용 응모 건수`() {
        val (first, second) = listOf("memberA", "memberB").map {
            createAndSaveMember(memberId = it, email = "$it@example.com", socialId = "$it-social")
        }
        val entered = createAndSaveEvent(title = "응모 이벤트", expiredAt = LocalDateTime.now().plusDays(7))
        val notEntered = createAndSaveEvent(title = "응모 없는 이벤트", expiredAt = LocalDateTime.now().plusDays(7))
        listOf(first, second).forEach { insertEntry(entered.id!!, it.id) }

        val html = getPage(getAdminSessionId(), "/admin/event")
            .statusCode(200)
            .body(containsString("button.dataset.entryCount"))
            .extract()
            .asString()

        assertThat(deleteButtonOf(html, entered.id!!)).contains("data-entry-count=\"2\"")
        assertThat(deleteButtonOf(html, notEntered.id!!)).contains("data-entry-count=\"0\"")
    }

    @Test
    @DisplayName("생성 화면의 유형 선택지는 서버 생성 허용 목록으로 그리고, 지금은 모든 유형(GENERAL·ATTENDANCE·GOOGLE_FORM·ENTRY)이다")
    fun `createPage - 유형 선택지`() {
        val typeSelect = getPage(getAdminSessionId(), "/admin/event/create")
            .statusCode(200)
            .contentType(containsString("text/html"))
            .body(containsString("class=\"nav-link active\" href=\"/admin/event\""))
            .body(containsString("<select class=\"form-select\" id=\"type\" name=\"type\">"))
            .body(containsString("<option value=\"GENERAL\">일반 이벤트(앱 안 참여 없음)</option>"))
            .body(containsString("<option value=\"ATTENDANCE\">출석체크</option>"))
            .body(containsString("<option value=\"GOOGLE_FORM\">구글폼 제출</option>"))
            .body(containsString("<option value=\"ENTRY\">응모</option>"))
            .body(containsString("id=\"googleFormUrl\""))
            .extract()
            .asString().substringAfter("id=\"type\" name=\"type\">").substringBefore("</select>")

        assertThat(AdminEventService.creatableTypes())
            .containsExactly(EventType.GENERAL, EventType.ATTENDANCE, EventType.GOOGLE_FORM, EventType.ENTRY)
        assertThat(Regex("<option value=\"([A-Z_]+)\">").findAll(typeSelect).map { it.groupValues[1] }.toList())
            .containsExactlyElementsOf(AdminEventService.creatableTypes().map { it.name })
    }

    @Test
    @DisplayName("목록은 GENERAL이 아닌 이벤트에만 유형 배지를 그린다")
    fun `listPage - 유형 배지`() {
        val past = LocalDateTime.now().minusDays(1)
        val events = EventType.entries.associateWith { type ->
            createAndSaveEvent(title = "${type.name} 이벤트", expiredAt = past, type = type)
        }

        val page = getPage(getAdminSessionId(), "/admin/event").statusCode(200)

        events.filterKeys { it != EventType.GENERAL }.forEach { (type, event) ->
            page.body(containsString(typeBadge(event, type)))
        }
        page.body(not(containsString("data-event-id=\"${events.getValue(EventType.GENERAL).id}\"")))
    }

    @Test
    @DisplayName("당첨자 화면은 현재 당첨자 memberId를 줄마다 채우고, 공지가 없으면 빈 폼을 띄운다")
    fun `winnersPage - 현재 당첨자 미리 채움과 빈 공지 폼`() {
        val adminSessionId = getAdminSessionId()
        createAndSaveMember(memberId = "memberA", email = "a@example.com", socialId = "a1")
        createAndSaveMember(memberId = "memberB", email = "b@example.com", socialId = "b1")
        val event = createAndSaveEvent(title = "당첨 이벤트", expiredAt = LocalDateTime.now().minusDays(1))
        putWinners(adminSessionId, event.id!!, listOf("memberA", "memberB"))

        getPage(adminSessionId, "/admin/event/${event.id}/winners")
            .statusCode(200)
            .body(containsString("class=\"nav-link active\" href=\"/admin/event\""))
            .body(containsString("memberA\nmemberB</textarea>"))
            .body(containsString("id=\"announcement-empty\""))
            .body(not(containsString("id=\"withdrawn-winner-notice\"")))
            .body(not(containsString("id=\"not-selectable-notice\"")))
    }

    @Test
    @DisplayName("탈퇴한 당첨자는 입력칸에서 빠지고 유지된다는 안내를 띄운다")
    fun `winnersPage - 탈퇴 당첨자 안내`() {
        val adminSessionId = getAdminSessionId()
        createAndSaveMember(memberId = "memberA", email = "a@example.com", socialId = "a1")
        val memberB = createAndSaveMember(memberId = "memberB", email = "b@example.com", socialId = "b1")
        val event = createAndSaveEvent(title = "탈퇴 이벤트", expiredAt = LocalDateTime.now().minusDays(1))
        putWinners(adminSessionId, event.id!!, listOf("memberA", "memberB"))
        memberJpaRepository.deleteById(memberB.id)

        getPage(adminSessionId, "/admin/event/${event.id}/winners")
            .statusCode(200)
            .body(containsString(">memberA</textarea>"))
            .body(containsString("탈퇴한 당첨자 1명은"))
    }

    @Test
    @DisplayName("공지가 있으면 폼을 미리 채운다")
    fun `winnersPage - 공지 미리 채움`() {
        val adminSessionId = getAdminSessionId()
        val event = createAndSaveEvent(title = "공지 이벤트", expiredAt = LocalDateTime.now().minusDays(1))
        RestAssured.given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(mapOf("title" to "당첨자 발표", "content" to "축하합니다", "announcedAt" to "2025-10-10"))
            .`when`()
            .put("/admin/api/v1/events/{eventId}/winner-announcement", event.id)
            .then()
            .statusCode(200)

        getPage(adminSessionId, "/admin/event/${event.id}/winners")
            .statusCode(200)
            .body(containsString("value=\"당첨자 발표\""))
            .body(containsString(">축하합니다</textarea>"))
            .body(containsString("value=\"2025-10-10\""))
            .body(not(containsString("id=\"announcement-empty\"")))
    }

    @Test
    @DisplayName("종료 전인 이벤트는 확인 버튼을 끄고 안내를 띄운다")
    fun `winnersPage - 종료 전이면 저장 불가 안내`() {
        val adminSessionId = getAdminSessionId()
        val event = createAndSaveEvent(title = "진행중 이벤트", expiredAt = LocalDateTime.now().plusDays(3))

        getPage(adminSessionId, "/admin/event/${event.id}/winners")
            .statusCode(200)
            .body(containsString("id=\"not-selectable-notice\""))
            .body(containsString("id=\"check-winners\" class=\"btn btn-outline-primary me-2\" disabled"))
    }

    @Test
    @DisplayName("응모 이벤트의 당첨자 화면은 응모자 수(탈퇴자 포함)·응모자 목록 링크·무작위 추첨 버튼과 닉네임 대조 안내를 보인다")
    fun `winnersPage - 응모 이벤트의 추첨 영역`() {
        val event = endedEntryEventWithWithdrawnEntrant()

        getPage(getAdminSessionId(), "/admin/event/${event.id}/winners")
            .statusCode(200)
            .body(containsString("<div class=\"card mb-4\" id=\"entry-draw\" data-event-id=\"${event.id}\">"))
            .body(containsString("<p class=\"mb-2\" id=\"entrant-count\">응모자 2명</p>"))
            .body(containsString("href=\"/admin/event/${event.id}/entrants\""))
            .body(containsString("id=\"entrants-link\" class=\"btn btn-sm btn-outline-secondary\" $NEW_TAB"))
            .body(containsString("<button type=\"button\" id=\"draw-entrants\" class=\"btn btn-outline-primary\">"))
            .body(containsString("'확인' 결과 표의 닉네임이 추첨 결과 표의 닉네임과 같은지 대조하고 저장하세요"))
            .body(containsString("'/admin/api/v1/events/' + eventId + '/entrants/draw'"))
            .body(containsString("document.getElementById('check-result').classList.add('d-none');"))
            .body(not(containsString("id=\"draw-not-selectable-notice\"")))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(value = EventType::class, names = ["ENTRY"], mode = EnumSource.Mode.EXCLUDE)
    @DisplayName(
        "응모 이벤트가 아니면 당첨자 화면에 응모자 수·목록 링크·추첨 버튼과 추첨 스크립트가 없고, " +
            "추가 요소를 붙인 두 이음매가 T4 전 출력과 같다"
    )
    fun `winnersPage - 응모 이벤트가 아니면 추첨 영역 없음`(type: EventType) {
        val ended = LocalDateTime.now().minusDays(1)
        val event = createAndSaveEvent(title = "${type.name} 이벤트", expiredAt = ended, type = type)

        getPage(getAdminSessionId(), "/admin/event/${event.id}/winners")
            .statusCode(200)
            .body(containsString("id=\"check-winners\""))
            .body(not(containsString("entry-draw")))
            .body(not(containsString("/entrants")))
            .body(not(containsString("draw-entrants")))
            .body(containsString("role=\"alert\"></div>\n\n        <div class=\"card mb-4\">\n"))
            .body(containsString("        })();\n    </script>\n</body>"))
    }

    @Test
    @DisplayName("종료 전인 응모 이벤트는 추첨 버튼을 끄고 종료 뒤에 뽑을 수 있다는 안내를 띄운다")
    fun `winnersPage - 종료 전 응모 이벤트`() {
        val upcomingEnd = LocalDateTime.now().plusDays(3)
        val event = createAndSaveEvent(title = "진행중 응모", expiredAt = upcomingEnd, type = EventType.ENTRY)

        getPage(getAdminSessionId(), "/admin/event/${event.id}/winners")
            .statusCode(200)
            .body(containsString("id=\"draw-not-selectable-notice\""))
            .body(containsString("id=\"draw-entrants\" class=\"btn btn-outline-primary\" disabled"))
            .body(containsString("응모자 0명"))
    }

    @Test
    @DisplayName("세션 없이 당첨자 화면에 접근하면 로그인으로 리다이렉트된다")
    fun `winnersPage - 미인증이면 302`() {
        RestAssured.given()
            .redirects().follow(false)
            .`when`()
            .get("/admin/event/1/winners")
            .then()
            .statusCode(302)
            .header("Location", endsWith("/admin/login"))
    }

    private fun getPage(adminSessionId: String, path: String): ValidatableResponse {
        return RestAssured.given()
            .sessionId(adminSessionId)
            .`when`()
            .get(path)
            .then()
    }

    private fun putWinners(adminSessionId: String, eventId: Long, memberIds: List<String>) {
        RestAssured.given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(mapOf("memberIds" to memberIds, "dryRun" to false))
            .`when`()
            .put("/admin/api/v1/events/{eventId}/winners", eventId)
            .then()
            .statusCode(200)
    }

    private fun activeTab(status: String): String {
        return "class=\"nav-link active\" href=\"/admin/event?status=$status\""
    }

    private fun insertAttendance(eventId: Long, memberPk: Long, date: String) {
        jdbcTemplate.update(
            "INSERT INTO event_attendance (event_id, member_id, attendance_date, created_at, updated_at) " +
                "VALUES (?, ?, ?, NOW(6), NOW(6))",
            eventId,
            memberPk,
            date
        )
    }

    private fun insertEntry(eventId: Long, memberPk: Long) {
        jdbcTemplate.update(
            "INSERT INTO event_entry (event_id, member_id, created_at, updated_at) VALUES (?, ?, NOW(6), NOW(6))",
            eventId,
            memberPk
        )
    }

    private fun endedEntryEventWithWithdrawnEntrant(): EventJpaEntity {
        val (stayer, leaver) = listOf("memberA", "memberB").map {
            createAndSaveMember(memberId = it, email = "$it@example.com", socialId = "$it-social")
        }
        val ended = LocalDateTime.now().minusDays(1)
        val event = createAndSaveEvent(title = "응모 이벤트", expiredAt = ended, type = EventType.ENTRY)
        listOf(stayer, leaver).forEach { insertEntry(event.id!!, it.id) }
        withdraw(leaver)
        return event
    }

    private fun deleteButtonOf(html: String, eventId: Long): String {
        val button = Regex("<button[^>]*\\bdata-id=\"$eventId\"[^>]*>")
        return requireNotNull(button.find(html)) { "삭제 버튼이 없다: eventId=$eventId" }.value
    }

    private fun typeBadge(event: EventJpaEntity, type: EventType): String {
        return "<span class=\"badge event-type-badge\" data-event-id=\"${event.id}\" " +
            "data-event-type=\"${type.name}\">${type.description}</span>"
    }

    private fun createAndSaveEvent(
        title: String,
        startedAt: LocalDateTime = LocalDateTime.now().minusDays(10),
        expiredAt: LocalDateTime,
        status: EventStatusType = EventStatusType.ACTIVE,
        type: EventType = EventType.GENERAL
    ): EventJpaEntity {
        val event = EventJpaEntity(
            title = title,
            startedAt = startedAt,
            expiredAt = expiredAt,
            status = status,
            thumbnailUrl = "https://example.com/thumbnail.jpg",
            type = type,
            googleFormUrl = "https://forms.gle/abc123".takeIf { type == EventType.GOOGLE_FORM }
        )
        return eventJpaRepository.save(event)
    }

    companion object {
        private const val NEW_TAB = "target=\"_blank\" rel=\"noopener\""
    }
}
