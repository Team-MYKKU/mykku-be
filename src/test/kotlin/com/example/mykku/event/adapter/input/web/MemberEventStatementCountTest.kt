package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.HibernateStatisticsDelta
import io.restassured.RestAssured
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.env.Environment
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("내가 참여한 이벤트 목록의 요청당 SQL 수 - 이벤트 수·기록 수와 관계없다 (N+1 없음)")
class MemberEventStatementCountTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var environment: Environment

    private val osivOn: Boolean by lazy {
        environment.getProperty("spring.jpa.open-in-view", Boolean::class.java, true)
    }

    @Test
    @DisplayName(
        "기록 없음·덜 찬 첫 쪽(이벤트 1개·6개)·꽉 찬 쪽·마지막 쪽 너머의 SQL 수이고, " +
            "이벤트 6개·기록 18행인 쪽도 이벤트 1개인 쪽과 같다"
    )
    fun `요청당 SQL 수`() {
        val idle = member("idle")
        val single = member("single")
        val many = member("many")
        saveRecords(single, eventCount = 1)
        saveRecords(many, eventCount = 6)

        val actual = linkedMapOf(
            "기록 없음" to statements(idle),
            "덜 찬 첫 쪽 - 이벤트 1개" to statements(single),
            "덜 찬 첫 쪽 - 이벤트 6개·기록 18행" to statements(many),
            "꽉 찬 첫 쪽" to statements(many, page = 0, size = 2),
            "꽉 찬 둘째 쪽" to statements(many, page = 1, size = 2),
            "마지막 쪽 너머" to statements(many, page = 9, size = 2)
        )

        assertThat(actual).containsExactlyEntriesOf(if (osivOn) EXPECTED_OSIV_ON else EXPECTED_OSIV_OFF)
    }

    private fun saveRecords(member: MemberJpaEntity, eventCount: Int) {
        repeat(eventCount) { index ->
            val event = saveEvent()
            val day = index * RECORDS_PER_EVENT.toLong()
            insertParticipation(event, member, BASE_TIME.plusDays(day))
            insertEntry(event, member, BASE_TIME.plusDays(day + 1))
            (2 until RECORDS_PER_EVENT).forEach { insertAttendance(event, member, BASE_TIME.plusDays(day + it)) }
        }
    }

    private fun statements(member: MemberJpaEntity, page: Int = 0, size: Int = 20): Long =
        HibernateStatisticsDelta(entityManagerFactory).statements {
            val response = RestAssured.given().headers(createAuthHeaders(member.id))
                .queryParam("page", page)
                .queryParam("size", size)
                .get("/api/v1/members/me/events")
            assertThat(response.statusCode).isEqualTo(200)
        }

    private fun saveEvent(): EventJpaEntity = eventJpaRepository.save(
        EventJpaEntity(
            title = "SQL 수 이벤트",
            startedAt = LocalDateTime.of(2026, 1, 1, 0, 0),
            expiredAt = LocalDateTime.of(2099, 12, 31, 0, 0),
            thumbnailUrl = "https://example.com/thumbnail.jpg"
        )
    )

    private fun member(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = "$memberId-social")

    private fun insertAttendance(event: EventJpaEntity, member: MemberJpaEntity, createdAt: LocalDateTime) {
        jdbcTemplate.update(
            "INSERT INTO event_attendance (event_id, member_id, attendance_date, created_at, updated_at) " +
                "VALUES (?, ?, ?, ?, ?)",
            event.id, member.id, createdAt.toLocalDate(), createdAt, createdAt
        )
    }

    private fun insertEntry(event: EventJpaEntity, member: MemberJpaEntity, createdAt: LocalDateTime) {
        insertMemberRow("event_entry", event, member, createdAt)
    }

    private fun insertParticipation(event: EventJpaEntity, member: MemberJpaEntity, createdAt: LocalDateTime) {
        insertMemberRow("event_participation", event, member, createdAt)
    }

    private fun insertMemberRow(table: String, event: EventJpaEntity, member: MemberJpaEntity, at: LocalDateTime) {
        jdbcTemplate.update(
            "INSERT INTO $table (event_id, member_id, created_at, updated_at) VALUES (?, ?, ?, ?)",
            event.id, member.id, at, at
        )
    }

    private companion object {
        const val RECORDS_PER_EVENT = 3
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 2, 1, 9, 0)
        val EXPECTED_OSIV_ON = linkedMapOf(
            "기록 없음" to 2L,
            "덜 찬 첫 쪽 - 이벤트 1개" to 3L,
            "덜 찬 첫 쪽 - 이벤트 6개·기록 18행" to 3L,
            "꽉 찬 첫 쪽" to 4L,
            "꽉 찬 둘째 쪽" to 4L,
            "마지막 쪽 너머" to 3L
        )
        val EXPECTED_OSIV_OFF = linkedMapOf(
            "기록 없음" to 3L,
            "덜 찬 첫 쪽 - 이벤트 1개" to 4L,
            "덜 찬 첫 쪽 - 이벤트 6개·기록 18행" to 4L,
            "꽉 찬 첫 쪽" to 5L,
            "꽉 찬 둘째 쪽" to 5L,
            "마지막 쪽 너머" to 4L
        )
    }
}
