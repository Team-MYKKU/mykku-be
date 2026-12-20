package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.UncheckedRowDelete
import io.restassured.RestAssured
import io.restassured.path.json.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName(
    "부모 행이 없는 고아 기록(외래 키 검사를 끄고 지운 상태) - 공개 상태 조건을 더한 뒤에도 내 목록의 내용·개수는 지금과 같다"
)
class OrphanRecordVisibilityControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val unchecked by lazy { UncheckedRowDelete(jdbcTemplate) }

    private lateinit var member: MemberJpaEntity
    private var boardId: Long = 0

    @BeforeEach
    fun setUp() {
        member = createAndSaveMember(memberId = "orphan01", email = "orphan@example.com", socialId = "orphan")
        boardId = createAndSaveBoard().id!!
    }

    @Test
    @DisplayName("내 당첨 이벤트 - 이벤트 행이 없는 당첨은 내용에서 빠지고 개수에는 남는다")
    fun `이벤트 고아 당첨`() {
        val kept = saveEvent()
        val gone = saveEvent()
        listOf(kept, gone).forEachIndexed { minute, id -> insertEventWinner(id, minute) }
        assertThat(unchecked.delete("event", gone)).isEqualTo(1)

        val page = page("/api/v1/events/my-awards")

        assertThat(page.getList("data.content.eventId", Long::class.java)).containsExactly(kept)
        assertThat(page.getLong("data.totalElements")).isEqualTo(2)
    }

    @Test
    @DisplayName("내 참여 이벤트 - 이벤트 행이 없는 출석은 내용에서 빠지고 꽉 찬 첫 쪽의 개수에는 남는다")
    fun `이벤트 고아 출석`() {
        val kept = saveEvent()
        val gone = saveEvent()
        listOf(kept, gone).forEach { insertAttendance(it) }
        assertThat(unchecked.delete("event", gone)).isEqualTo(1)

        val page = page("/api/v1/members/me/events?size=1")

        assertThat(page.getList("data.content.id", Long::class.java)).containsExactly(kept)
        assertThat(page.getLong("data.totalElements")).isEqualTo(2)
    }

    @Test
    @DisplayName("내 참여 콘테스트 - 콘테스트 행이 없는 참여는 내용에서 빠지고 꽉 찬 첫 쪽의 개수에는 남는다")
    fun `콘테스트 고아 참여`() {
        val kept = saveContest()
        val gone = saveContest()
        listOf(kept, gone).forEachIndexed { minute, id -> insertContestParticipation(id, minute) }
        assertThat(unchecked.delete("contest", gone)).isEqualTo(1)

        val page = page("/api/v1/members/me/contests?size=1")

        assertThat(page.getList("data.content.id", Long::class.java)).containsExactly(kept)
        assertThat(page.getLong("data.totalElements")).isEqualTo(2)
    }

    @Test
    @DisplayName("내 수상 미리보기 - 최근 3개를 자른 뒤 콘테스트 행이 없는 수상을 빼므로 2개가 남는다")
    fun `콘테스트 고아 수상 미리보기`() {
        val contests = (0..3).map { saveContest() }
        contests.forEachIndexed { minute, id ->
            insertContestWinner(insertContestParticipation(id, minute), id, minute)
        }
        assertThat(unchecked.delete("contest", contests[3])).isEqualTo(1)

        val preview = page("/api/v1/contests/my-awards/preview").getList("data.contestId", Long::class.java)

        assertThat(preview).containsExactly(contests[2], contests[1])
    }

    private fun saveEvent(): Long {
        val now = LocalDateTime.now()
        return eventJpaRepository.save(
            EventJpaEntity(
                title = "이벤트", startedAt = now.minusDays(3), expiredAt = now.plusDays(4),
                status = EventStatusType.WINNER_SELECTED, thumbnailUrl = "https://example.com/e.jpg"
            )
        ).id!!
    }

    private fun saveContest(): Long {
        val now = LocalDateTime.now()
        return contestJpaRepository.save(
            ContestJpaEntity(
                title = "콘테스트", startedAt = now.minusDays(10), expiredAt = now.minusDays(1),
                status = ContestStatusType.WINNER_SELECTED, thumbnailUrl = "https://example.com/c.jpg"
            )
        ).id!!
    }

    private fun insertEventWinner(eventId: Long, minute: Int) {
        jdbcTemplate.update(
            "INSERT INTO event_participation (event_id, member_id, created_at, updated_at) VALUES (?, ?, ?, ?)",
            eventId, member.id, at(minute), at(minute)
        )
        jdbcTemplate.update(
            "INSERT INTO event_winner (event_id, participation_id, created_at, updated_at) " +
                "SELECT ?, id, ?, ? FROM event_participation WHERE event_id = ?",
            eventId, at(minute), at(minute), eventId
        )
    }

    private fun insertAttendance(eventId: Long) {
        jdbcTemplate.update(
            "INSERT INTO event_attendance (event_id, member_id, attendance_date, created_at, updated_at) " +
                "VALUES (?, ?, ?, NOW(6), NOW(6))",
            eventId, member.id, LocalDate.of(2026, 12, 1)
        )
    }

    private fun insertContestParticipation(contestId: Long, minute: Int): Long {
        jdbcTemplate.update(
            "INSERT INTO feed (title, content, like_count, comment_count, board_id, member_id, created_at, " +
                "updated_at) VALUES (?, '본문', 0, 0, ?, ?, NOW(6), NOW(6))",
            "피드$contestId", boardId, member.id
        )
        val feedId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM feed", Long::class.java)!!
        jdbcTemplate.update(
            "INSERT INTO contest_participation (member_id, contest_id, feed_id, created_at, updated_at) " +
                "VALUES (?, ?, ?, ?, ?)",
            member.id, contestId, feedId, at(minute), at(minute)
        )
        return jdbcTemplate.queryForObject(
            "SELECT id FROM contest_participation WHERE feed_id = ?", Long::class.java, feedId
        )!!
    }

    private fun insertContestWinner(participationId: Long, contestId: Long, minute: Int) {
        jdbcTemplate.update(
            "INSERT INTO contest_winner (winner_rank, award_title, description, acceptance_speech, contest_id, " +
                "participation_id, created_at, updated_at) VALUES (1, NULL, '', '', ?, ?, ?, ?)",
            contestId, participationId, at(minute), at(minute)
        )
    }

    private fun at(minute: Int): LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0).plusMinutes(minute.toLong())

    private fun page(path: String): JsonPath {
        val response = RestAssured.given().headers(createAuthHeaders(member.id)).get(path)
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response.jsonPath()
    }
}
