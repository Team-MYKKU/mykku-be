package com.example.mykku.event.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("EventRepositoryAdapter findParticipatedByMemberPk 통합 테스트 - 출석·응모·당첨 참여 기록을 합친 내 참여 이벤트")
class EventParticipatedRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var eventRepository: EventRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var member: MemberJpaEntity
    private lateinit var events: List<EventJpaEntity>

    @BeforeEach
    fun setUp() {
        repeat(SPACER_EVENT_COUNT) { saveEvent("간격 이벤트") }
        member = createAndSaveMember(memberId = "participant", email = "participant@example.com", socialId = "ps")
        events = (1..4).map { saveEvent("참여 이벤트 $it") }
    }

    @Test
    @DisplayName(
        "세 기록을 이벤트마다 한 건으로 합쳐 가장 늦은 기록 시각 최신순, 같은 시각이면 이벤트 ID 오름차순으로 주고 " +
            "꽉 찬 첫 쪽의 totalElements는 기록 6행이 아니라 이벤트 4개다"
    )
    fun `세 기록 합치기와 정렬`() {
        insertParticipation(events[0], member.id, day = 2)
        listOf(1L, 8L).forEach { insertAttendance(events[0], member.id, day = it) }
        insertEntry(events[1], member.id, day = 5)
        insertAttendance(events[2], member.id, day = 5)
        insertParticipation(events[3], member.id, day = 6)

        val page = find(member.id, PageRequest.of(0, 4))

        assertThat(idsOf(page)).containsExactly(events[0].id, events[3].id, events[1].id, events[2].id)
        assertThat(page.totalElements).isEqualTo(4)
    }

    @Test
    @DisplayName("다른 회원과 탈퇴한 회원(member_id NULL)의 기록은 꽉 찬 첫 쪽의 내용과 totalElements에 넣지 않는다")
    fun `다른 회원과 탈퇴한 회원의 기록`() {
        val other = createAndSaveMember(memberId = "other", email = "other@example.com", socialId = "os")
        insertEntry(events[0], member.id, day = 1)
        insertAttendance(events[0], other.id, day = 2)
        insertParticipation(events[1], other.id, day = 3)
        insertEntry(events[2], null, day = 4)
        insertAttendance(events[3], null, day = 5)
        insertParticipation(events[3], null, day = 6)

        val page = find(member.id, PageRequest.of(0, 1))

        assertThat(idsOf(page)).containsExactly(events[0].id)
        assertThat(page.totalElements).isEqualTo(1)
    }

    @Test
    @DisplayName("마지막 쪽 너머의 페이지는 내용이 비고 totalElements는 이벤트 수다")
    fun `마지막 쪽 너머`() {
        listOf(1L, 2L, 3L).forEach { insertAttendance(events[0], member.id, day = it) }
        insertEntry(events[1], member.id, day = 4)
        insertParticipation(events[2], member.id, day = 5)

        val page = find(member.id, PageRequest.of(5, 2))

        assertThat(page.content).isEmpty()
        assertThat(page.totalElements).isEqualTo(3)
    }

    @Test
    @DisplayName("기록이 없는 회원과 없는 회원 PK는 빈 페이지다 (회원 확인 MB001은 UseCase가 한다)")
    fun `기록 없는 회원과 없는 회원`() {
        insertEntry(events[0], member.id, day = 1)
        val idle = createAndSaveMember(memberId = "idle", email = "idle@example.com", socialId = "is")

        val pages = listOf(idle.id, MISSING_MEMBER_PK).map { find(it, PageRequest.of(0, 10)) }

        assertThat(pages).allSatisfy {
            assertThat(it.content).isEmpty()
            assertThat(it.totalElements).isZero()
        }
    }

    @Test
    @DisplayName("돌려주는 이벤트는 영속성 컨텍스트를 비운 뒤 findById로 다시 읽은 이벤트와 모든 필드가 같다")
    fun `도메인 변환`() {
        val event = saveFormEvent()
        insertParticipation(event, member.id, day = 1)

        val found = find(member.id, PageRequest.of(0, 10)).content.single()
        flushAndClear()

        assertThat(found).usingRecursiveComparison().isEqualTo(eventRepository.findById(EventId(event.id!!)))
    }

    private fun find(memberPk: Long, pageable: PageRequest): Page<Event> {
        flushAndClear()
        return eventRepository.findParticipatedByMemberPk(memberPk, ViewerScope.GENERAL.visibilities, pageable)
    }

    private fun idsOf(page: Page<Event>): List<Long> =
        page.content.map { it.id.value }

    private fun saveFormEvent(): EventJpaEntity = eventJpaRepository.save(
        EventJpaEntity(
            title = "구글폼 이벤트",
            subTitle = "부제목",
            description = "설명",
            startedAt = LocalDateTime.of(2026, 3, 1, 10, 0, 0, 120_000_000),
            expiredAt = LocalDateTime.of(2026, 3, 31, 23, 59, 59),
            status = EventStatusType.WINNER_SELECTED,
            thumbnailUrl = "https://example.com/form.jpg",
            type = EventType.GOOGLE_FORM,
            googleFormUrl = "https://forms.gle/abc123"
        )
    )

    private fun saveEvent(title: String): EventJpaEntity = eventJpaRepository.save(
        EventJpaEntity(
            title = title,
            startedAt = LocalDateTime.of(2026, 1, 1, 0, 0),
            expiredAt = LocalDateTime.of(2026, 12, 31, 0, 0),
            thumbnailUrl = "https://example.com/thumbnail.jpg"
        )
    )

    private fun insertAttendance(event: EventJpaEntity, memberPk: Long?, day: Long) {
        val createdAt = BASE_TIME.plusDays(day)
        jdbcTemplate.update(
            "INSERT INTO event_attendance (event_id, member_id, attendance_date, created_at, updated_at) " +
                "VALUES (?, ?, ?, ?, ?)",
            event.id, memberPk, createdAt.toLocalDate(), createdAt, createdAt
        )
    }

    private fun insertEntry(event: EventJpaEntity, memberPk: Long?, day: Long) {
        insertMemberRow("event_entry", event, memberPk, day)
    }

    private fun insertParticipation(event: EventJpaEntity, memberPk: Long?, day: Long) {
        insertMemberRow("event_participation", event, memberPk, day)
    }

    private fun insertMemberRow(table: String, event: EventJpaEntity, memberPk: Long?, day: Long) {
        val createdAt = BASE_TIME.plusDays(day)
        jdbcTemplate.update(
            "INSERT INTO $table (event_id, member_id, created_at, updated_at) VALUES (?, ?, ?, ?)",
            event.id, memberPk, createdAt, createdAt
        )
    }

    private companion object {
        const val SPACER_EVENT_COUNT = 10
        const val MISSING_MEMBER_PK = 999_999L
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0, 0, 654_321_000)
    }
}
