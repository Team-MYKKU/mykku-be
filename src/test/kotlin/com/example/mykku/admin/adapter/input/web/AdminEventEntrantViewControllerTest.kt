package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.endsWith
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("AdminEventEntrantViewController 통합 테스트(응모자 목록)")
class AdminEventEntrantViewControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String
    private lateinit var event: EventJpaEntity
    private lateinit var entryIds: List<Long>

    @BeforeEach
    fun seedEntrants() {
        adminSessionId = getAdminSessionId()
        event = saveEvent(EventType.ENTRY)
        val leaver = member("leaver", "떠난닉")
        val entrants = listOf(member("zulu", "줄루"), leaver, member("alpha", "알파"))
            .plus(listOf(noMemberIdMember(), noNicknameMember()))
        entryIds = entrants.mapIndexed { minute, entrant ->
            insertEntry(event.id!!, entrant.id, ENTERED_AT.plusMinutes(minute.toLong()))
        } + insertEntry(event.id!!, member("mike", "마이크").id, ENTERED_AT.minusDays(1))
        withdraw(leaver)
    }

    @Test
    @DisplayName("응모 id 오름차순(응모 시각 순서가 아님)으로 순번·아이디·닉네임·응모 시각(초까지)·추첨 대상 여부를 보인다")
    fun `entrantsPage - 응모 순서와 행 내용`() {
        val html = page().statusCode(200).extract().asString()

        assertThat(rowIds(html)).containsExactlyElementsOf(entryIds)
        assertThat(rowOf(html, 0)).contains(">1</td>", "<code>zulu</code>", "줄루", "2026-12-08 10:00:00", ">대상<")
        assertThat(rowOf(html, 2)).contains(">3</td>", "<code>alpha</code>", "알파", "2026-12-08 10:02:00")
        assertThat(rowOf(html, 5)).`as`("가장 이른 시각이지만 가장 늦게 응모 행이 생긴 회원")
            .contains(">6</td>", "<code>mike</code>", "마이크", "2026-12-07 10:00:00")
        assertThat(html).contains("총 6건", "class=\"nav-link active\" href=\"/admin/event\"")
            .contains("href=\"/admin/event/${event.id}/winners\"")
    }

    @Test
    @DisplayName(
        "탈퇴한 응모자는 '탈퇴한 회원', 아이디가 없는 회원은 아이디 '(미설정)', 닉네임이 없는 회원은 닉네임 '(미설정)'으로 보이고 " +
            "셋 다 추첨 제외다. 복사 버튼은 아이디가 있을 때만 있다"
    )
    fun `entrantsPage - 탈퇴자와 아이디·닉네임 없는 회원`() {
        val html = page().statusCode(200).extract().asString()

        assertThat(rowOf(html, 1)).contains("탈퇴한 회원", "추첨 제외").doesNotContain("떠난닉", "leaver", "copy-member-id")
        assertThat(rowOf(html, 3)).contains("(미설정)", "아이디없음", "추첨 제외").doesNotContain("copy-member-id")
        assertThat(rowOf(html, 4)).contains("<code>nonick</code>", "copy-member-id", ">(미설정)</span>", "추첨 제외")
            .doesNotContain(">대상<")
    }

    @Test
    @DisplayName("추첨 대상 행에는 그 아이디를 담은 복사 버튼이 있다")
    fun `entrantsPage - 아이디 복사 버튼`() {
        val html = page().statusCode(200).extract().asString()

        assertThat(rowOf(html, 0)).contains("class=\"btn btn-sm btn-outline-secondary ms-2 copy-member-id\"")
            .contains("data-member-id=\"zulu\"")
        assertThat(Regex("data-member-id=\"([^\"]+)\"").findAll(html).map { it.groupValues[1] }.toList())
            .containsExactly("zulu", "alpha", "nonick", "mike")
    }

    @Test
    @DisplayName("size로 나눠 보이고, 다음 페이지 순번은 앞 페이지에 이어지며, 페이지 링크는 size를 유지하고 양 끝의 이전·다음은 꺼진다")
    fun `entrantsPage - 페이지`() {
        val first = page("page" to "0", "size" to "2").statusCode(200).extract().asString()
        val last = page("page" to "2", "size" to "2").statusCode(200).extract().asString()

        assertThat(rowIds(first)).containsExactlyElementsOf(entryIds.take(2))
        assertThat(first).contains("id=\"entrant-pagination\"", "1 / 3 페이지")
            .contains("href=\"/admin/event/${event.id}/entrants?page=1&amp;size=2\"")
        assertThat(pageItemState(first, "이전", DISABLED_LINK)).isEqualTo("page-item disabled")
        assertThat(first).doesNotContainPattern("<a class=\"page-link\"$LINK>이전</a>")
        assertThat(rowIds(last)).containsExactlyElementsOf(entryIds.takeLast(2))
        assertThat(rowOf(last, 0)).contains(">5</td>")
        assertThat(last).contains("3 / 3 페이지", "총 6건")
        assertThat(pageItemState(last, "다음")).isEqualTo("page-item disabled")
    }

    @Test
    @DisplayName("마지막 페이지를 넘은 page는 빈 목록이고, 페이지 번호는 있는 페이지(1~3)만 그리며 다음은 꺼진다")
    fun `entrantsPage - 범위 밖 page`() {
        val html = page("page" to "10", "size" to "2").statusCode(200).extract().asString()

        assertThat(rowIds(html)).isEmpty()
        assertThat(html).contains("id=\"entrant-empty\"", "총 6건")
        assertThat(Regex(">(\\d+)</a>").findAll(html).map { it.groupValues[1] }.toList()).containsExactly("1", "2", "3")
        assertThat(pageItemState(html, "다음")).isEqualTo("page-item disabled")
    }

    @Test
    @DisplayName("응모자가 없으면 빈 안내를 보이고 페이지 이동이 없다")
    fun `entrantsPage - 응모자 없음`() {
        val empty = saveEvent(EventType.ENTRY)

        val html = page(eventId = empty.id!!).statusCode(200).extract().asString()

        assertThat(html).contains("id=\"entrant-empty\"", "총 0건").doesNotContain("entrant-pagination", "entrant-row")
    }

    @Test
    @DisplayName("닉네임과 이벤트 제목은 HTML 이스케이프해서 보여 준다")
    fun `entrantsPage - XSS 이스케이프`() {
        val unsafe = saveEvent(EventType.ENTRY, title = "<script>alert(1)</script>")
        insertEntry(unsafe.id!!, member("xss", "<b>닉</b>").id, ENTERED_AT)

        val html = page(eventId = unsafe.id!!).statusCode(200).extract().asString()

        assertThat(html).contains("&lt;script&gt;alert(1)&lt;/script&gt;", "&lt;b&gt;닉&lt;/b&gt;")
            .doesNotContain("<script>alert(1)", "<b>닉")
    }

    @Test
    @DisplayName("없는 이벤트는 404 EV001이다")
    fun `entrantsPage - 없는 이벤트`() {
        page(eventId = 999_999L).statusCode(404).body("code", equalTo(EventErrorCode.EVENT_NOT_FOUND.code))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(value = EventType::class, names = ["ENTRY"], mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("ENTRY가 아닌 이벤트는 400 EV108이다")
    fun `entrantsPage - 응모 이벤트가 아님`(type: EventType) {
        val other = saveEvent(type)

        page(eventId = other.id!!).statusCode(400).body("code", equalTo(EventErrorCode.EVENT_TYPE_MISMATCH.code))
    }

    @Test
    @DisplayName("page와 size는 PageableValidator 규칙(C103, C104)으로 검사한다")
    fun `entrantsPage - page size 검증`() {
        page("page" to "-1").statusCode(400).body("code", equalTo(CommonErrorCode.INVALID_PAGE_NUMBER.code))
        page("size" to "0").statusCode(400).body("code", equalTo(CommonErrorCode.INVALID_PAGE_SIZE.code))
        page("size" to "1001").statusCode(400).body("code", equalTo(CommonErrorCode.INVALID_PAGE_SIZE.code))
    }

    @Test
    @DisplayName("세션 없이 접근하면 로그인으로 리다이렉트된다")
    fun `entrantsPage - 미인증이면 302`() {
        RestAssured.given().redirects().follow(false)
            .`when`().get("/admin/event/{eventId}/entrants", event.id)
            .then().statusCode(302).header("Location", endsWith("/admin/login"))
    }

    private fun page(vararg params: Pair<String, String>, eventId: Long = event.id!!): ValidatableResponse {
        return RestAssured.given().sessionId(adminSessionId).queryParams(params.toMap())
            .`when`().get("/admin/event/{eventId}/entrants", eventId).then()
    }

    private fun pageItemState(html: String, label: String, link: String = LINK): String {
        val item = Regex("<li class=\"([^\"]+)\">\\s*<a class=\"page-link\"$link>$label</a>")
        return requireNotNull(item.find(html)) { "$label 링크가 없다" }.groupValues[1]
    }

    private fun rowOf(html: String, index: Int): String {
        val rows = Regex("<tr class=\"entrant-row\".*?</tr>", RegexOption.DOT_MATCHES_ALL).findAll(html).toList()
        return rows[index].value
    }

    private fun rowIds(html: String): List<Long> {
        return Regex("data-entry-id=\"(\\d+)\"").findAll(html).map { it.groupValues[1].toLong() }.toList()
    }

    private fun member(memberId: String, nickname: String): MemberJpaEntity {
        return createAndSaveMember(
            memberId = memberId,
            nickname = nickname,
            email = "$memberId@example.com",
            socialId = "$memberId-social"
        )
    }

    private fun noMemberIdMember(): MemberJpaEntity {
        return createAndSaveEmailMember(email = "noid@example.com", password = "pw", nickname = "아이디없음")
    }

    private fun noNicknameMember(): MemberJpaEntity {
        return createAndSaveEmailMember(email = "nonick@example.com", password = "pw", memberId = "nonick")
    }

    private fun insertEntry(eventId: Long, memberPk: Long, enteredAt: LocalDateTime): Long {
        jdbcTemplate.update(
            "INSERT INTO event_entry (event_id, member_id, created_at, updated_at) VALUES (?, ?, ?, ?)",
            eventId,
            memberPk,
            enteredAt,
            enteredAt
        )
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM event_entry", Long::class.java)!!
    }

    private fun saveEvent(type: EventType, title: String = "${type.name} 응모자 이벤트"): EventJpaEntity {
        return eventJpaRepository.save(
            EventJpaEntity(
                title = title,
                startedAt = LocalDateTime.of(2026, 12, 1, 0, 0),
                expiredAt = LocalDateTime.of(2026, 12, 15, 0, 0),
                thumbnailUrl = "https://example.com/thumbnail.jpg",
                type = type,
                googleFormUrl = "https://forms.gle/abc123".takeIf { type == EventType.GOOGLE_FORM }
            )
        )
    }

    companion object {
        private const val LINK = "\\s+href=\"[^\"]*\""
        private const val DISABLED_LINK = " aria-disabled=\"true\""
        private val ENTERED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 8, 10, 0, 0, 123_456_000)
    }
}
