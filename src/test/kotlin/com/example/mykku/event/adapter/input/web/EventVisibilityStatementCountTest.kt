package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.HibernateStatisticsDelta
import io.restassured.RestAssured
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("이벤트 공개 상태와 요청당 SQL 수 - 쪽이 덜 찼는지·꽉 찼는지가 같으면 숨긴 이벤트 유무·보는 범위와 관계없이 같다")
class EventVisibilityStatementCountTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    private lateinit var general: MemberJpaEntity
    private lateinit var tester: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        general = createAndSaveMember(memberId = "general01", email = "general@example.com", socialId = "general")
        tester = createAndSaveMember(memberId = "tester01", email = "tester@example.com", socialId = "tester")
        markTester(tester.id)
    }

    @Test
    @DisplayName("E1 목록 - 덜 찬 첫 쪽은 회원·목록 2문장, 꽉 찬 첫 쪽은 COUNT를 더해 3문장이다")
    fun `목록 문장 수`() {
        repeat(2) { saveEvent(PUBLIC, general) }
        val before = listOf(statements(general, LIST, 20), statements(general, LIST, 1))
        listOf(TESTER_ONLY, PRIVATE).forEach { saveEvent(it, general) }

        val after = listOf(general, tester).map { listOf(statements(it, LIST, 20), statements(it, LIST, 1)) }

        assertThat(before).containsExactly(2L, 3L)
        assertThat(after).containsOnly(before)
    }

    @Test
    @DisplayName("E10 내 당첨 - 덜 찬 첫 쪽은 회원·당첨·이벤트 3문장, 꽉 찬 첫 쪽은 COUNT를 더해 4문장이고 이벤트 조인으로 문장이 늘지 않는다")
    fun `내 당첨 문장 수`() {
        listOf(general, tester).forEach { member -> repeat(2) { saveEvent(PUBLIC, member) } }
        val before = listOf(statements(general, MY_AWARDS, 20), statements(general, MY_AWARDS, 1))
        listOf(general, tester).forEach { member -> listOf(TESTER_ONLY, PRIVATE).forEach { saveEvent(it, member) } }

        val after = listOf(general, tester).map { listOf(statements(it, MY_AWARDS, 20), statements(it, MY_AWARDS, 1)) }

        assertThat(before).containsExactly(3L, 4L)
        assertThat(after).containsOnly(before)
    }

    private fun statements(member: MemberJpaEntity, path: String, size: Int): Long =
        HibernateStatisticsDelta(entityManagerFactory).statements {
            val response = RestAssured.given().headers(createAuthHeaders(member.id)).queryParam("size", size).get(path)
            assertThat(response.statusCode).isEqualTo(200)
        }

    private fun saveEvent(visibility: String, winner: MemberJpaEntity) {
        val now = LocalDateTime.now()
        val entity = EventJpaEntity(
            title = "문장 수 이벤트", startedAt = now.minusDays(3), expiredAt = now.plusDays(4),
            status = EventStatusType.WINNER_SELECTED, thumbnailUrl = "https://example.com/t.jpg"
        )
        val id = eventJpaRepository.save(entity).id!!
        jdbcTemplate.update("UPDATE event SET visibility = ? WHERE id = ?", visibility, id)
        jdbcTemplate.update(INSERT_PARTICIPATION, id, winner.id)
        jdbcTemplate.update(INSERT_WINNER, id, id, winner.id)
    }

    private companion object {
        const val PRIVATE = "PRIVATE"
        const val TESTER_ONLY = "TESTER_ONLY"
        const val PUBLIC = "PUBLIC"
        const val LIST = "/api/v1/events?status=ALL"
        const val MY_AWARDS = "/api/v1/events/my-awards"
        const val INSERT_PARTICIPATION = "INSERT INTO event_participation (event_id, member_id, created_at, " +
            "updated_at) VALUES (?, ?, NOW(6), NOW(6))"
        const val INSERT_WINNER = "INSERT INTO event_winner (event_id, participation_id, created_at, updated_at) " +
            "SELECT ?, id, NOW(6), NOW(6) FROM event_participation WHERE event_id = ? AND member_id = ?"
    }
}
