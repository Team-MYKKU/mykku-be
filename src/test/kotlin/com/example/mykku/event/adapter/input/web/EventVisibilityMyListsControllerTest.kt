package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.path.json.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("이벤트 공개 상태 노출 통합 테스트 - 내 당첨(E10)·내 참여(E11) 목록과 개수에서 숨긴 이벤트가 빠진다")
class EventVisibilityMyListsControllerTest : BaseControllerTest() {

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
    @DisplayName("E10 내 당첨 이벤트")
    inner class MyAwards {

        private lateinit var public: List<Long>
        private var testerOnly: Long = 0
        private var private: Long = 0

        @BeforeEach
        fun seed() {
            public = listOf(saveEvent("공개1", PUBLIC), saveEvent("공개2", PUBLIC))
            testerOnly = saveEvent("테스터만", TESTER_ONLY)
            private = saveEvent("비공개", PRIVATE)
            listOf(general, tester).forEach { member ->
                val order = listOf(public[0], testerOnly, private, public[1])
                order.forEachIndexed { minute, eventId -> insertWinner(eventId, member, minute) }
            }
        }

        @Test
        @DisplayName("일반 회원은 공개 이벤트 당첨만, 테스터는 공개와 테스터만 당첨을 최근 당첨 순으로 받는다")
        fun `내 당첨 목록`() {
            assertThat(ids(general, MY_AWARDS, "eventId")).containsExactly(public[1], public[0])
            assertThat(ids(tester, MY_AWARDS, "eventId")).containsExactly(public[1], testerOnly, public[0])
        }

        @Test
        @DisplayName("꽉 찬 첫 쪽(size=1)의 개수·쪽 수도 보이는 당첨만 센다")
        fun `내 당첨 개수`() {
            val generalPage = page(general, "$MY_AWARDS?size=1")
            val testerPage = page(tester, "$MY_AWARDS?size=1")

            assertThat(generalPage.getList("data.content.eventId", Long::class.java)).containsExactly(public[1])
            assertThat(generalPage.getLong("data.totalElements")).isEqualTo(2)
            assertThat(generalPage.getInt("data.totalPages")).isEqualTo(2)
            assertThat(testerPage.getLong("data.totalElements")).isEqualTo(3)
        }
    }

    @Nested
    @DisplayName("E11 내 참여 이벤트")
    inner class MyEvents {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = ["participation", "entry", "attendance"])
        @DisplayName("숨긴 이벤트의 당첨 지정·응모·출석 기록은 각각 목록과 꽉 찬 첫 쪽 개수에서 빠진다")
        fun `기록 종류마다 숨긴 이벤트가 빠진다`(record: String) {
            val hidden = saveEvent("숨김", TESTER_ONLY)
            val public = saveEvent("공개", PUBLIC)
            insertRecord(record, hidden, general, minute = 5)
            insertRecord("attendance", public, general, minute = 1)

            val page = page(general, "$MY_EVENTS?size=1")

            assertThat(page.getList("data.content.id", Long::class.java)).containsExactly(public)
            assertThat(page.getLong("data.totalElements")).isEqualTo(1)
            assertThat(page.getBoolean("data.isLast")).isTrue()
        }

        @Test
        @DisplayName("세 기록이 모두 숨긴 이벤트에 있으면 일반 회원 목록은 비어 있고, 테스터는 테스터만 이벤트를 받되 비공개는 받지 않는다")
        fun `일반 회원과 테스터`() {
            val testerOnly = saveEvent("테스터만", TESTER_ONLY)
            val private = saveEvent("비공개", PRIVATE)
            val public = saveEvent("공개", PUBLIC)
            listOf(general, tester).forEach { member ->
                insertRecord("participation", testerOnly, member, minute = 3)
                insertRecord("entry", private, member, minute = 2)
                insertRecord("attendance", public, member, minute = 1)
            }

            assertThat(ids(general, MY_EVENTS, "id")).containsExactly(public)
            assertThat(ids(tester, MY_EVENTS, "id")).containsExactly(testerOnly, public)
            assertThat(page(tester, "$MY_EVENTS?size=1").getLong("data.totalElements")).isEqualTo(2)
        }
    }

    private fun saveEvent(title: String, visibility: String): Long {
        val now = LocalDateTime.now()
        val entity = EventJpaEntity(
            title = title, startedAt = now.minusDays(3), expiredAt = now.plusDays(4),
            status = EventStatusType.WINNER_SELECTED, thumbnailUrl = "https://example.com/$title.jpg"
        )
        val id = eventJpaRepository.save(entity).id!!
        jdbcTemplate.update("UPDATE event SET visibility = ? WHERE id = ?", visibility, id)
        return id
    }

    private fun insertWinner(eventId: Long, member: MemberJpaEntity, minute: Int) {
        val participationId = insertParticipation(eventId, member, minute)
        jdbcTemplate.update(
            "INSERT INTO event_winner (event_id, participation_id, created_at, updated_at) VALUES (?, ?, ?, ?)",
            eventId, participationId, at(minute), at(minute)
        )
    }

    private fun insertParticipation(eventId: Long, member: MemberJpaEntity, minute: Int): Long {
        jdbcTemplate.update(
            "INSERT INTO event_participation (event_id, member_id, created_at, updated_at) VALUES (?, ?, ?, ?)",
            eventId, member.id, at(minute), at(minute)
        )
        val sql = "SELECT id FROM event_participation WHERE event_id = ? AND member_id = ?"
        return jdbcTemplate.queryForObject(sql, Long::class.java, eventId, member.id)!!
    }

    private fun insertRecord(record: String, eventId: Long, member: MemberJpaEntity, minute: Int) {
        when (record) {
            "participation" -> insertParticipation(eventId, member, minute)
            "entry" -> jdbcTemplate.update(
                "INSERT INTO event_entry (event_id, member_id, created_at, updated_at) VALUES (?, ?, ?, ?)",
                eventId, member.id, at(minute), at(minute)
            )
            else -> jdbcTemplate.update(
                "INSERT INTO event_attendance (event_id, member_id, attendance_date, created_at, updated_at) " +
                    "VALUES (?, ?, ?, ?, ?)",
                eventId, member.id, LocalDate.of(2026, 12, 1), at(minute), at(minute)
            )
        }
    }

    private fun at(minute: Int): LocalDateTime = BASE.plusMinutes(minute.toLong())

    private fun ids(member: MemberJpaEntity, path: String, field: String): List<Long> =
        page(member, path).getList("data.content.$field", Long::class.java)

    private fun page(member: MemberJpaEntity, path: String): JsonPath {
        val response = RestAssured.given().headers(createAuthHeaders(member.id)).get(path)
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response.jsonPath()
    }

    private companion object {
        const val PRIVATE = "PRIVATE"
        const val TESTER_ONLY = "TESTER_ONLY"
        const val PUBLIC = "PUBLIC"
        const val MY_AWARDS = "/api/v1/events/my-awards"
        const val MY_EVENTS = "/api/v1/members/me/events"
        val BASE: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
