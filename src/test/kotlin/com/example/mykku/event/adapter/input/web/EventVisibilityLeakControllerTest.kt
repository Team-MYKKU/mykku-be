package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("이벤트 공개 상태 노출 통합 테스트 - 비공개·테스터만 이벤트는 일반 회원·비로그인에게 없는 이벤트와 같다(E1~E9)")
class EventVisibilityLeakControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var general: MemberJpaEntity
    private lateinit var tester: MemberJpaEntity

    @BeforeEach
    fun setUpMembers() {
        (1..3).forEach { createAndSaveMember(memberId = "spacer$it", email = "sp$it@example.com", socialId = "sp$it") }
        general = createAndSaveMember(memberId = "general01", email = "general@example.com", socialId = "general")
        tester = createAndSaveMember(memberId = "tester01", email = "tester@example.com", socialId = "tester")
        markTester(tester.id)
    }

    @Nested
    @DisplayName("E1 목록")
    inner class ListEvents {

        private lateinit var ids: Map<String, Long>

        @BeforeEach
        fun seed() {
            ids = LIST_ROWS.mapIndexed { index, (name, active, visibility) ->
                name to saveEvent(name, active = active, visibility = visibility, createdMinute = index)
            }.toMap()
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.example.mykku.event.adapter.input.web.EventVisibilityLeakControllerTest#listCases")
        @DisplayName("일반 회원은 공개 이벤트만, 테스터는 공개와 테스터만을 받고 비공개는 아무도 받지 않는다")
        fun `앱 목록 쿼리별 노출`(query: String, generalNames: List<String>, testerNames: List<String>) {
            val generalIds = listIds(general, query)
            val testerIds = listIds(tester, query)

            assertThat(generalIds).containsExactlyElementsOf(generalNames.map { ids.getValue(it) })
            assertThat(testerIds).containsExactlyElementsOf(testerNames.map { ids.getValue(it) })
            assertThat(testerIds.filter { it in generalIds }).containsExactlyElementsOf(generalIds)
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = ["status=ALL", "status=ACTIVE&sortType=LATEST", "status=EXPIRED"])
        @DisplayName("꽉 찬 첫 쪽(size=1)의 개수·쪽 수·마지막 여부도 보이는 이벤트만 센다")
        fun `개수도 보이는 이벤트만`(query: String) {
            val generalPage = list(general, "$query&size=1")
            val testerPage = list(tester, "$query&size=1")

            val publicCount = PUBLIC_COUNTS.getValue(query)
            assertThat(generalPage.jsonPath().getLong("data.totalElements")).isEqualTo(publicCount)
            assertThat(generalPage.jsonPath().getLong("data.totalPages")).isEqualTo(publicCount)
            assertThat(generalPage.jsonPath().getBoolean("data.isLast")).isEqualTo(publicCount == 1L)
            assertThat(testerPage.jsonPath().getLong("data.totalElements")).isEqualTo(TESTER_COUNTS.getValue(query))
        }
    }

    @Nested
    @DisplayName("E2·E3 상세·내 상태")
    inner class Detail {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = ["", "/my-status"])
        @DisplayName("일반 회원에게 테스터만·비공개는 없는 이벤트와 같은 404 EV001이고, 테스터는 테스터만만 200이다")
        fun `상세와 내 상태`(suffix: String) {
            val testerOnly = saveEvent("테스터만", visibility = TESTER_ONLY)
            val private = saveEvent("비공개", visibility = PRIVATE)
            val public = saveEvent("공개", visibility = PUBLIC)

            assertNotFound(get(general, "/api/v1/events/$testerOnly$suffix"))
            assertNotFound(get(general, "/api/v1/events/$private$suffix"))
            assertThat(get(general, "/api/v1/events/$public$suffix").statusCode).isEqualTo(200)
            assertThat(get(tester, "/api/v1/events/$testerOnly$suffix").statusCode).isEqualTo(200)
            assertNotFound(get(tester, "/api/v1/events/$private$suffix"))
        }
    }

    @Nested
    @DisplayName("E4~E6 출석·응모·구글폼")
    inner class Writes {

        @Test
        @DisplayName("출석 - 일반 회원은 테스터만 이벤트에 404 EV001이고 행이 없으며, 테스터는 출석하고 비공개에는 테스터도 404다")
        fun `출석`() {
            val testerOnly = saveEvent("출석", EventType.ATTENDANCE, visibility = TESTER_ONLY)
            val private = saveEvent("비공개 출석", EventType.ATTENDANCE, visibility = PRIVATE)

            assertNotFound(post(general, "/api/v1/events/$testerOnly/attendance"))
            assertThat(rows("event_attendance", testerOnly, general)).isZero()
            assertThat(post(tester, "/api/v1/events/$testerOnly/attendance").statusCode).isEqualTo(200)
            assertThat(rows("event_attendance", testerOnly, tester)).isEqualTo(1)
            assertNotFound(post(tester, "/api/v1/events/$private/attendance"))
            assertThat(rows("event_attendance", private, tester)).isZero()
        }

        @Test
        @DisplayName("응모 - 일반 회원은 테스터만 이벤트에 404 EV001이고 행이 없으며, 테스터는 응모하고 비공개에는 테스터도 404다")
        fun `응모`() {
            val testerOnly = saveEvent("응모", EventType.ENTRY, visibility = TESTER_ONLY)
            val private = saveEvent("비공개 응모", EventType.ENTRY, visibility = PRIVATE)

            assertNotFound(post(general, "/api/v1/events/$testerOnly/entry"))
            assertThat(rows("event_entry", testerOnly, general)).isZero()
            assertThat(post(tester, "/api/v1/events/$testerOnly/entry").statusCode).isEqualTo(200)
            assertThat(rows("event_entry", testerOnly, tester)).isEqualTo(1)
            assertNotFound(post(tester, "/api/v1/events/$private/entry"))
            assertThat(rows("event_entry", private, tester)).isZero()
        }

        @Test
        @DisplayName("구글폼 - 일반 회원은 테스터만 이벤트에 404 EV001로 링크를 받지 못하고, 테스터는 받고 비공개에는 테스터도 404다")
        fun `구글폼`() {
            val testerOnly = saveEvent("구글폼", EventType.GOOGLE_FORM, visibility = TESTER_ONLY)
            val private = saveEvent("비공개 구글폼", EventType.GOOGLE_FORM, visibility = PRIVATE)

            assertNotFound(get(general, "/api/v1/events/$testerOnly/google-form"))
            assertThat(get(tester, "/api/v1/events/$testerOnly/google-form").jsonPath().getString("data.googleFormUrl"))
                .isEqualTo(FORM_URL)
            assertNotFound(get(tester, "/api/v1/events/$private/google-form"))
        }
    }

    @Nested
    @DisplayName("숨김 판정은 첫 조회 바로 뒤다(존재 은닉 순서)")
    inner class ErrorOrder {

        @Test
        @DisplayName("숨긴 이벤트는 유형이 틀려도(EV108), 시작 전이어도(EV102), 프로필이 미완성이어도(MB201) EV001이다")
        fun `숨긴 이벤트는 다른 에러보다 EV001이 먼저다`() {
            val generalType = saveEvent("일반 유형", EventType.GENERAL, visibility = TESTER_ONLY)
            val notStarted = saveEvent("시작 전", EventType.ATTENDANCE, visibility = TESTER_ONLY, startsInDays = 2)
            val inProgress = saveEvent("진행 중", EventType.ATTENDANCE, visibility = TESTER_ONLY)
            val incomplete = createAndSaveEmailMember(email = "incomplete@example.com", password = "encoded")

            assertNotFound(post(general, "/api/v1/events/$generalType/attendance"))
            assertNotFound(post(general, "/api/v1/events/$notStarted/attendance"))
            assertNotFound(post(incomplete, "/api/v1/events/$inProgress/attendance"))
            assertNotFound(get(general, "/api/v1/events/$generalType/google-form"))
        }

        @Test
        @DisplayName("공개 이벤트의 에러 순서는 지금 그대로다(EV108 → EV102 → MB201)")
        fun `공개 이벤트의 에러 순서`() {
            val generalType = saveEvent("일반 유형", EventType.GENERAL, visibility = PUBLIC)
            val notStarted = saveEvent("시작 전", EventType.ATTENDANCE, visibility = PUBLIC, startsInDays = 2)
            val inProgress = saveEvent("진행 중", EventType.ATTENDANCE, visibility = PUBLIC)
            val incomplete = createAndSaveEmailMember(email = "incomplete@example.com", password = "encoded")

            assertError(post(general, "/api/v1/events/$generalType/attendance"), EventErrorCode.EVENT_TYPE_MISMATCH)
            assertError(post(general, "/api/v1/events/$notStarted/attendance"), EventErrorCode.EVENT_NOT_ACTIVE)
            val incompleteResponse = post(incomplete, "/api/v1/events/$inProgress/attendance")
            assertError(incompleteResponse, MemberErrorCode.PROFILE_NOT_COMPLETED)
            assertThat(post(general, "/api/v1/events/$inProgress/attendance").statusCode).isEqualTo(200)
        }

        @Test
        @DisplayName("응모도 숨긴 이벤트는 유형이 틀려도(EV108), 시작 전이어도(EV102), 프로필이 미완성이어도(MB201) EV001이고 행이 없다")
        fun `숨긴 이벤트 응모는 다른 에러보다 EV001이 먼저다`() {
            val generalType = saveEvent("일반 유형", EventType.GENERAL, visibility = PRIVATE)
            val notStarted = saveEvent("시작 전", EventType.ENTRY, visibility = TESTER_ONLY, startsInDays = 2)
            val inProgress = saveEvent("진행 중", EventType.ENTRY, visibility = TESTER_ONLY)
            val incomplete = createAndSaveEmailMember(email = "incomplete@example.com", password = "encoded")

            assertNotFound(post(general, "/api/v1/events/$generalType/entry"))
            assertNotFound(post(general, "/api/v1/events/$notStarted/entry"))
            assertNotFound(post(incomplete, "/api/v1/events/$inProgress/entry"))
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM event_entry", Int::class.java)).isZero()
        }

        @Test
        @DisplayName("공개 이벤트의 응모 에러 순서는 지금 그대로다(EV108 → EV102 → MB201 → EV301)")
        fun `공개 이벤트의 응모 에러 순서`() {
            val generalType = saveEvent("일반 유형", EventType.GENERAL, visibility = PUBLIC)
            val notStarted = saveEvent("시작 전", EventType.ENTRY, visibility = PUBLIC, startsInDays = 2)
            val inProgress = saveEvent("진행 중", EventType.ENTRY, visibility = PUBLIC)
            val incomplete = createAndSaveEmailMember(email = "incomplete@example.com", password = "encoded")

            assertError(post(general, "/api/v1/events/$generalType/entry"), EventErrorCode.EVENT_TYPE_MISMATCH)
            assertError(post(general, "/api/v1/events/$notStarted/entry"), EventErrorCode.EVENT_NOT_ACTIVE)
            assertError(post(incomplete, "/api/v1/events/$inProgress/entry"), MemberErrorCode.PROFILE_NOT_COMPLETED)
            assertThat(post(general, "/api/v1/events/$inProgress/entry").statusCode).isEqualTo(200)
            assertError(post(general, "/api/v1/events/$inProgress/entry"), EventErrorCode.ALREADY_PARTICIPATED)
        }
    }

    @Nested
    @DisplayName("E7~E9 당첨 상태·당첨자·발표")
    inner class Winners {

        @Test
        @DisplayName("내 당첨 상태 - 숨긴 이벤트는 발표 전이어도(EV403) EV001이고, 테스터는 테스터만 이벤트를 지금 규칙으로 받는다")
        fun `내 당첨 상태`() {
            val selected = saveEvent("발표함", visibility = TESTER_ONLY, status = EventStatusType.WINNER_SELECTED)
            val notAnnounced = saveEvent("발표 전", visibility = TESTER_ONLY)
            val publicNotAnnounced = saveEvent("공개 발표 전", visibility = PUBLIC)

            assertNotFound(get(general, "/api/v1/events/$selected/my-winner-status"))
            assertNotFound(get(general, "/api/v1/events/$notAnnounced/my-winner-status"))
            assertThat(get(tester, "/api/v1/events/$selected/my-winner-status").jsonPath().getBoolean("data.isWinner"))
                .isFalse()
            val notAnnouncedForTester = get(tester, "/api/v1/events/$notAnnounced/my-winner-status")
            assertError(notAnnouncedForTester, EventErrorCode.WINNER_NOT_ANNOUNCED)
            val publicForGeneral = get(general, "/api/v1/events/$publicNotAnnounced/my-winner-status")
            assertError(publicForGeneral, EventErrorCode.WINNER_NOT_ANNOUNCED)
        }

        @Test
        @DisplayName("내 당첨 상태 - 비공개 이벤트는 테스터에게도 발표 여부와 관계없이 404 EV001이다")
        fun `내 당첨 상태 비공개는 테스터도 404`() {
            val selected = saveEvent("비공개 발표함", visibility = PRIVATE, status = EventStatusType.WINNER_SELECTED)
            val notAnnounced = saveEvent("비공개 발표 전", visibility = PRIVATE)

            assertNotFound(get(tester, "/api/v1/events/$selected/my-winner-status"))
            assertNotFound(get(tester, "/api/v1/events/$notAnnounced/my-winner-status"))
        }

        @Test
        @DisplayName("당첨자 목록 - 숨긴 이벤트는 비로그인·일반 회원·테스터 토큰 모두 404 EV001이다(선택 인증 없음, 일반 범위 고정)")
        fun `당첨자 목록`() {
            val testerOnly = saveEvent("테스터만", visibility = TESTER_ONLY, status = EventStatusType.WINNER_SELECTED)
            val public = saveEvent("공개", visibility = PUBLIC, status = EventStatusType.WINNER_SELECTED)

            assertNotFound(anonymous().get("/api/v1/events/$testerOnly/winners"))
            assertNotFound(get(general, "/api/v1/events/$testerOnly/winners"))
            assertNotFound(get(tester, "/api/v1/events/$testerOnly/winners"))
            assertThat(anonymous().get("/api/v1/events/$public/winners").statusCode).isEqualTo(200)
        }

        @Test
        @DisplayName("발표 공지 - 숨긴 이벤트는 공지가 있어도 없어도(EV404) 404 EV001이고, 공개 이벤트는 지금 규칙(EV404)이다")
        fun `발표 공지`() {
            val announced = saveEvent("공지 있음", visibility = TESTER_ONLY, status = EventStatusType.WINNER_SELECTED)
            insertAnnouncement(announced)
            val unannounced = saveEvent("공지 없음", visibility = PRIVATE)
            val public = saveEvent("공개 공지 없음", visibility = PUBLIC)

            assertNotFound(anonymous().get("/api/v1/events/$announced/winner-announcement"))
            assertNotFound(get(tester, "/api/v1/events/$announced/winner-announcement"))
            assertNotFound(anonymous().get("/api/v1/events/$unannounced/winner-announcement"))
            val publicResponse = anonymous().get("/api/v1/events/$public/winner-announcement")
            assertError(publicResponse, EventErrorCode.WINNER_ANNOUNCEMENT_NOT_FOUND)
        }
    }

    @Nested
    @DisplayName("공개 이벤트 응답은 숨긴 이벤트가 생겨도 바이트 그대로다")
    inner class PublicBytes {

        @Test
        @DisplayName("숨긴 이벤트를 만들기 전후로 일반 회원의 목록·상세 응답 본문이 같다")
        fun `숨긴 이벤트 전후 공개 응답`() {
            val public = saveEvent("공개", visibility = PUBLIC, createdMinute = 0)
            val before = listOf(listBody(), detailBody(public))

            saveEvent("테스터만", visibility = TESTER_ONLY, createdMinute = 1)
            saveEvent("비공개", visibility = PRIVATE, createdMinute = 2)

            assertThat(listOf(listBody(), detailBody(public))).isEqualTo(before)
        }

        private fun listBody(): String = String(list(general, "status=ALL").asByteArray(), Charsets.UTF_8)

        private fun detailBody(eventId: Long): String =
            String(get(general, "/api/v1/events/$eventId").asByteArray(), Charsets.UTF_8)
    }

    @Nested
    @DisplayName("어드민 화면은 공개 상태와 상관없이 모든 이벤트를 보인다")
    inner class Admin {

        @Test
        @DisplayName("어드민 목록·수정·당첨자 화면은 비공개·테스터만 이벤트도 200이고 당첨자 화면은 발표 공지를 읽는다")
        fun `어드민 화면`() {
            val session = getAdminSessionId()
            val private = saveEvent("비공개 이벤트 제목", visibility = PRIVATE, status = EventStatusType.WINNER_SELECTED)
            insertAnnouncement(private)
            val testerOnly = saveEvent("테스터만 이벤트 제목", visibility = TESTER_ONLY)

            val listHtml = admin(session).get("/admin/event").then().statusCode(200).extract().asString()
            assertThat(listHtml).contains("비공개 이벤트 제목", "테스터만 이벤트 제목")
            admin(session).get("/admin/event/$testerOnly/edit").then().statusCode(200)
            val winnersHtml = admin(session).get("/admin/event/$private/winners").then().statusCode(200)
                .extract().asString()
            assertThat(winnersHtml).contains(ANNOUNCEMENT_TITLE)
        }

        @Test
        @DisplayName("비공개 응모 이벤트도 어드민 응모자 화면은 200이고, 마감 뒤 추첨도 200이다")
        fun `어드민 응모자·추첨`() {
            val session = getAdminSessionId()
            val private = saveEvent("비공개 응모 이벤트", EventType.ENTRY, active = false, visibility = PRIVATE)

            admin(session).get("/admin/event/$private/entrants").then().statusCode(200)
            val draw = admin(session).contentType(ContentType.JSON).body("""{"count":1}""")
                .post("/admin/api/v1/events/$private/entrants/draw")

            assertThat(draw.statusCode).`as`(draw.asString()).isEqualTo(200)
            assertThat(draw.jsonPath().getLong("data.eventId")).isEqualTo(private)
        }
    }

    private fun saveEvent(
        title: String,
        type: EventType = EventType.GENERAL,
        active: Boolean = true,
        visibility: String,
        status: EventStatusType = EventStatusType.ACTIVE,
        startsInDays: Long = -3,
        createdMinute: Int? = null
    ): Long {
        val now = LocalDateTime.now()
        val entity = EventJpaEntity(
            title = title, startedAt = now.plusDays(startsInDays), expiredAt = expiry(active, now), status = status,
            thumbnailUrl = "https://example.com/$title.jpg", type = type,
            googleFormUrl = FORM_URL.takeIf { type == EventType.GOOGLE_FORM }
        )
        val id = eventJpaRepository.save(entity).id!!
        jdbcTemplate.update("UPDATE event SET visibility = ? WHERE id = ?", visibility, id)
        createdMinute?.let { setCreatedAt(id, BASE.plusMinutes(it.toLong())) }
        return id
    }

    private fun setCreatedAt(eventId: Long, createdAt: LocalDateTime) {
        jdbcTemplate.update("UPDATE event SET created_at = ? WHERE id = ?", createdAt, eventId)
    }

    private fun expiry(active: Boolean, now: LocalDateTime): LocalDateTime =
        if (active) now.plusDays(4) else now.minusDays(1)

    private fun insertAnnouncement(eventId: Long) {
        jdbcTemplate.update(
            "INSERT INTO event_winner_announcement (event_id, title, content, announced_at, created_at, updated_at) " +
                "VALUES (?, ?, '내용', ?, NOW(6), NOW(6))",
            eventId, ANNOUNCEMENT_TITLE, LocalDate.of(2026, 12, 1)
        )
    }

    private fun rows(table: String, eventId: Long, member: MemberJpaEntity): Int = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM $table WHERE event_id = ? AND member_id = ?", Int::class.java, eventId, member.id
    )!!

    private fun listIds(member: MemberJpaEntity, query: String): List<Long> =
        list(member, query).jsonPath().getList("data.content.id", Long::class.java)

    private fun list(member: MemberJpaEntity, query: String): Response {
        val response = get(member, "/api/v1/events?$query")
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response
    }

    private fun anonymous(): RequestSpecification = RestAssured.given()

    private fun admin(session: String): RequestSpecification = RestAssured.given().sessionId(session)

    private fun get(member: MemberJpaEntity, path: String): Response =
        RestAssured.given().headers(createAuthHeaders(member.id)).get(path)

    private fun post(member: MemberJpaEntity, path: String): Response =
        RestAssured.given().headers(createAuthHeaders(member.id)).post(path)

    private fun assertNotFound(response: Response) = assertError(response, EventErrorCode.EVENT_NOT_FOUND)

    private fun assertError(response: Response, errorCode: DomainErrorCode) =
        ErrorResponseBytes.assertExact(response, errorCode)

    companion object {
        private const val PRIVATE = "PRIVATE"
        private const val TESTER_ONLY = "TESTER_ONLY"
        private const val PUBLIC = "PUBLIC"
        private const val FORM_URL = "https://docs.google.com/forms/d/e/visibility/viewform"
        private const val ANNOUNCEMENT_TITLE = "당첨자 발표 공지 제목"
        private val BASE: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
        private val LIST_ROWS = listOf(
            Triple("aPublic1", true, PUBLIC), Triple("aTester", true, TESTER_ONLY), Triple("aPrivate", true, PRIVATE),
            Triple("aPublic2", true, PUBLIC), Triple("ePublic", false, PUBLIC), Triple("eTester", false, TESTER_ONLY),
            Triple("ePrivate", false, PRIVATE)
        )
        private const val ACTIVE_LATEST = "status=ACTIVE&sortType=LATEST"
        private val PUBLIC_COUNTS = mapOf("status=ALL" to 3L, ACTIVE_LATEST to 2L, "status=EXPIRED" to 1L)
        private val TESTER_COUNTS = mapOf("status=ALL" to 5L, ACTIVE_LATEST to 3L, "status=EXPIRED" to 2L)

        @JvmStatic
        fun listCases(): List<Arguments> = listOf(
            Arguments.of("status=ALL", listOf("ePublic", "aPublic2", "aPublic1"),
                listOf("eTester", "ePublic", "aPublic2", "aTester", "aPublic1")),
            Arguments.of("status=ACTIVE&sortType=LATEST", listOf("aPublic2", "aPublic1"),
                listOf("aPublic2", "aTester", "aPublic1")),
            Arguments.of("status=ACTIVE&sortType=POPULAR", listOf("aPublic2", "aPublic1"),
                listOf("aPublic2", "aTester", "aPublic1")),
            Arguments.of("status=ACTIVE&sortType=OLDEST", listOf("aPublic1", "aPublic2"),
                listOf("aPublic1", "aTester", "aPublic2")),
            Arguments.of("status=EXPIRED", listOf("ePublic"), listOf("eTester", "ePublic"))
        )
    }
}
