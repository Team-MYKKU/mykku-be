package com.example.mykku.event.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventEntryJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.application.port.output.EventEntryRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.entity.EventEntry
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.domain.PageRequest
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("EventEntryRepositoryAdapter 통합 테스트")
class EventEntryRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var eventEntryRepository: EventEntryRepository

    @Autowired
    private lateinit var eventEntryJpaRepository: EventEntryJpaRepository

    @Autowired
    private lateinit var eventRepository: EventRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var event: EventJpaEntity
    private lateinit var member: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        event = saveEvent("응모 이벤트")
        saveMember("padding")
        member = saveMember("entrant")
        assertThat(member.id).`as`("이벤트 id와 회원 id가 달라야 두 인자를 뒤바꾼 조회를 잡는다").isNotEqualTo(event.id)
    }

    @Nested
    @DisplayName("save")
    inner class Save {

        @Test
        @DisplayName("응모를 저장하면 id가 생기고, 다시 읽어도 이벤트·회원이 그대로다")
        fun `저장 - 다시 읽기`() {
            val saved = eventEntryRepository.save(entry(event, member))
            flushAndClear()

            val stored = eventEntryJpaRepository.findById(saved.id.value).orElseThrow()
            assertThat(saved.id.value).isPositive()
            assertThat(stored.eventId).isEqualTo(event.id)
            assertThat(stored.memberId).isEqualTo(member.id)
            assertThat(stored.toDomain().id).isEqualTo(saved.id)
            assertThat(stored.toDomain().eventId).isEqualTo(saved.eventId).isEqualTo(eventId(event))
            assertThat(stored.toDomain().memberId).isEqualTo(saved.memberId).isEqualTo(member.id)
        }

        @Test
        @DisplayName("같은 이벤트·회원을 다시 저장하면 EV301이고, 원인으로 유니크 제약 위반을 남긴다")
        fun `저장 - 같은 이벤트·회원 중복은 EV301`() {
            eventEntryRepository.save(entry(event, member))

            val exception = assertThrows<EventException> { eventEntryRepository.save(entry(event, member)) }

            assertThat(exception.errorCode).isEqualTo(EventErrorCode.ALREADY_PARTICIPATED)
            assertThat(exception.cause).isInstanceOf(DataIntegrityViolationException::class.java)
        }

        @Test
        @DisplayName("다른 회원과 다른 이벤트의 응모는 겹치지 않는다")
        fun `저장 - 다른 회원과 다른 이벤트는 허용`() {
            eventEntryRepository.save(entry(event, member))

            eventEntryRepository.save(entry(event, saveMember("other")))
            eventEntryRepository.save(entry(saveEvent("다른 이벤트"), member))
            flushAndClear()

            assertThat(eventEntryJpaRepository.count()).isEqualTo(3)
        }

        @Test
        @DisplayName("없는 이벤트를 가리키는 외래 키 위반은 EV301로 바꾸지 않고 그대로 던진다")
        fun `저장 - 이벤트 외래 키 위반은 그대로`() {
            val orphan = EventEntry.create(EventId(MISSING_ID), member.id)

            val exception = assertThrows<DataIntegrityViolationException> { eventEntryRepository.save(orphan) }

            assertThat(exception).isNotInstanceOf(EventException::class.java)
        }

        @Test
        @DisplayName("없는 회원을 가리키는 외래 키 위반도 EV301로 바꾸지 않는다")
        fun `저장 - 회원 외래 키 위반은 그대로`() {
            val orphan = EventEntry.create(eventId(event), MISSING_ID)

            assertThrows<DataIntegrityViolationException> { eventEntryRepository.save(orphan) }
        }
    }

    @Nested
    @DisplayName("existsByEventIdAndMemberId")
    inner class Exists {

        @Test
        @DisplayName("응모 여부는 이벤트와 회원이 모두 같을 때만 true다")
        fun `조회 - 응모 여부`() {
            val otherMember = saveMember("other")
            val otherEvent = saveEvent("다른 이벤트")
            eventEntryRepository.save(entry(event, member))
            flushAndClear()

            assertThat(eventEntryRepository.existsByEventIdAndMemberId(eventId(event), member.id)).isTrue()
            assertThat(eventEntryRepository.existsByEventIdAndMemberId(eventId(event), otherMember.id)).isFalse()
            assertThat(eventEntryRepository.existsByEventIdAndMemberId(eventId(otherEvent), member.id)).isFalse()
        }
    }

    @Nested
    @DisplayName("회원 탈퇴·이벤트 삭제")
    inner class Deletion {

        @Test
        @DisplayName("회원을 지우면 응모 행은 member_id NULL로 남고, 같은 이벤트에 탈퇴자 행이 여럿이어도 된다")
        fun `탈퇴 - member_id NULL로 보존`() {
            val otherMember = saveMember("other")
            eventEntryRepository.save(entry(event, member))
            eventEntryRepository.save(entry(event, otherMember))
            flushAndClear()

            memberJpaRepository.deleteById(member.id)
            memberJpaRepository.deleteById(otherMember.id)
            flushAndClear()

            val rows = eventEntryJpaRepository.findAll()
            assertThat(rows).hasSize(2).allSatisfy { assertThat(it.memberId).isNull() }
            assertThat(rows.map { it.toDomain().memberId }).containsOnlyNulls()
            assertThat(eventEntryRepository.countByEventIds(listOf(eventId(event)))).containsEntry(event.id!!, 2)
            assertThat(eventEntryRepository.existsByEventIdAndMemberId(eventId(event), member.id)).isFalse()
        }

        @Test
        @DisplayName("이벤트를 JPQL로 지우면 그 이벤트의 응모 행만 CASCADE로 사라진다")
        fun `이벤트 삭제 - CASCADE`() {
            val keptEvent = saveEvent("남는 이벤트")
            eventEntryRepository.save(entry(event, member))
            eventEntryRepository.save(entry(keptEvent, member))
            flushAndClear()

            eventRepository.deleteById(eventId(event))
            flushAndClear()

            assertThat(rowsOf(event)).isZero()
            assertThat(rowsOf(keptEvent)).isOne()
        }
    }

    @Nested
    @DisplayName("countByEventIds")
    inner class CountByEventIds {

        @Test
        @DisplayName("이벤트별 응모 행 수를 세고, 응모가 없는 이벤트는 맵에 넣지 않는다")
        fun `건수 - 이벤트별`() {
            val other = saveEvent("다른 이벤트")
            val empty = saveEvent("응모 없는 이벤트")
            eventEntryRepository.save(entry(event, member))
            eventEntryRepository.save(entry(event, saveMember("other")))
            eventEntryRepository.save(entry(other, member))

            val counts = eventEntryRepository.countByEventIds(listOf(event, other, empty).map { eventId(it) })

            assertThat(counts).containsExactlyInAnyOrderEntriesOf(mapOf(event.id!! to 2, other.id!! to 1))
        }

        @Test
        @DisplayName("빈 목록이면 조회하지 않고 빈 맵을 준다")
        fun `건수 - 빈 목록`() {
            assertThat(eventEntryRepository.countByEventIds(emptyList())).isEmpty()
        }
    }

    @Nested
    @DisplayName("PR4b 추첨·응모자 목록용 조회")
    inner class EntrantQueries {

        @Test
        @DisplayName("추첨 대상 회원은 응모 id 오름차순(회원 id 순서가 아님)이고, 탈퇴자와 다른 이벤트 응모는 뺀다")
        fun `추첨 대상 - 응모 순서`() {
            val (first, second, third) = listOf("m1", "m2", "m3").map { saveMember(it) }
            val withdrawn = saveMember("withdrawn")
            listOf(third, withdrawn, first, second).forEach { eventEntryRepository.save(entry(event, it)) }
            eventEntryRepository.save(entry(saveEvent("다른 이벤트"), member))
            memberJpaRepository.deleteById(withdrawn.id)
            flushAndClear()

            val memberIds = eventEntryRepository.findEntrantMemberIds(eventId(event))

            assertThat(memberIds).containsExactly(third.id, first.id, second.id)
        }

        @Test
        @DisplayName("응모자 페이지는 응모 id 오름차순이고 탈퇴자 행(회원 없음)도 담으며, 전체 건수는 그 이벤트의 응모 수다")
        fun `응모자 페이지 - 응모 순서와 건수`() {
            val (first, second, withdrawn) = listOf("p1", "p2", "p3").map { saveMember(it) }
            val saved = listOf(second, withdrawn, first).map { eventEntryRepository.save(entry(event, it)) }
            eventEntryRepository.save(entry(saveEvent("다른 이벤트"), member))
            memberJpaRepository.deleteById(withdrawn.id)
            flushAndClear()

            val firstPage = eventEntryRepository.findByEventId(eventId(event), PageRequest.of(0, 2))
            val lastPage = eventEntryRepository.findByEventId(eventId(event), PageRequest.of(1, 2))

            assertThat(firstPage.content.map { it.id }).containsExactly(saved[0].id, saved[1].id)
            assertThat(firstPage.content.map { it.memberId }).containsExactly(second.id, null)
            assertThat(lastPage.content.map { it.memberId }).containsExactly(first.id)
            assertThat(firstPage.totalElements).isEqualTo(3)
            assertThat(firstPage.totalPages).isEqualTo(2)
        }
    }

    private fun entry(event: EventJpaEntity, member: MemberJpaEntity): EventEntry {
        return EventEntry.create(eventId(event), member.id)
    }

    private fun eventId(event: EventJpaEntity): EventId = EventId(event.id!!)

    private fun rowsOf(event: EventJpaEntity): Int {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM event_entry WHERE event_id = ?",
            Int::class.java,
            event.id
        )!!
    }

    private fun saveMember(name: String): MemberJpaEntity {
        return createAndSaveMember(memberId = name, email = "$name@example.com", socialId = "$name-social")
    }

    private fun saveEvent(title: String): EventJpaEntity {
        return eventJpaRepository.save(
            EventJpaEntity(
                title = title,
                startedAt = LocalDateTime.of(2026, 12, 1, 0, 0),
                expiredAt = LocalDateTime.of(2026, 12, 8, 0, 0),
                thumbnailUrl = "https://example.com/thumbnail.jpg",
                type = EventType.ENTRY
            )
        )
    }

    companion object {
        private const val MISSING_ID = 999_999L
    }
}
