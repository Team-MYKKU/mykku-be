package com.example.mykku.event.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.event.adapter.output.persistence.entity.EventAttendanceJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventEntryJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventImageJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventParticipationJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventWinnerAnnouncementJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventWinnerJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventAttendanceJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventEntryJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventImageJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventParticipationJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventWinnerAnnouncementJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventWinnerJpaRepository
import com.example.mykku.event.application.port.output.EventImageRepository
import com.example.mykku.event.application.port.output.EventParticipationRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.application.port.output.EventWinnerRepository
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventParticipationId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("이벤트 참여·당첨·이미지·이벤트 어댑터 이벤트 간 격리 통합 테스트")
class EventCrossEventIsolationRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var eventParticipationRepository: EventParticipationRepository

    @Autowired
    private lateinit var eventWinnerRepository: EventWinnerRepository

    @Autowired
    private lateinit var eventImageRepository: EventImageRepository

    @Autowired
    private lateinit var eventRepository: EventRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var eventParticipationJpaRepository: EventParticipationJpaRepository

    @Autowired
    private lateinit var eventWinnerJpaRepository: EventWinnerJpaRepository

    @Autowired
    private lateinit var eventImageJpaRepository: EventImageJpaRepository

    @Autowired
    private lateinit var eventWinnerAnnouncementJpaRepository: EventWinnerAnnouncementJpaRepository

    @Autowired
    private lateinit var eventAttendanceJpaRepository: EventAttendanceJpaRepository

    @Autowired
    private lateinit var eventEntryJpaRepository: EventEntryJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var target: SeededEvent
    private lateinit var other: SeededEvent
    private lateinit var targetBefore: Map<String, List<Long>>
    private lateinit var otherBefore: Map<String, List<Long>>

    @BeforeEach
    fun setUp() {
        val members = listOf(saveMember("first"), saveMember("second"))
        other = seedEvent("other", members)
        target = seedEvent("target", members)
        assertThat(other.id).`as`("다른 이벤트 id가 더 작아야 대상 id 이하를 지우는 범위 오류가 드러난다").isLessThan(target.id)
        flushAndClear()
        targetBefore = rowIdsOf(target.id)
        otherBefore = rowIdsOf(other.id)
        assertThat(targetBefore.values + otherBefore.values).allSatisfy { assertThat(it).isNotEmpty() }
    }

    @Test
    @DisplayName("findAllByEventId - 그 이벤트의 참여만 id 오름차순으로 읽고, 같은 회원의 다른 이벤트 참여는 섞지 않는다")
    fun `findAllByEventId - 대상 이벤트의 참여만 읽는다`() {
        assertThat(readParticipationIds(target.id)).containsExactlyElementsOf(targetBefore.getValue(PARTICIPATION))
        assertThat(readParticipationIds(other.id)).containsExactlyElementsOf(otherBefore.getValue(PARTICIPATION))
    }

    @Test
    @DisplayName("deleteAllByIdIn - 지정한 참여만 지우고 그 참여의 당첨 행은 FK CASCADE로 함께 사라지며, 같은 이벤트의 다른 참여와 다른 이벤트 행은 그대로다")
    fun `deleteAllByIdIn - 지정한 참여만 지운다`() {
        val (kept, removed) = target.winners

        eventParticipationRepository.deleteAllByIdIn(listOf(EventParticipationId(removed.participationId)))
        flushAndClear()

        assertThat(rowIdsOf(target.id)).isEqualTo(
            targetBefore + (PARTICIPATION to listOf(kept.participationId)) + (WINNER to listOf(kept.winnerId))
        )
        assertThat(rowIdsOf(other.id)).isEqualTo(otherBefore)
    }

    @Test
    @DisplayName("deleteAllByParticipationIds - 지정한 참여의 당첨만 지우고, 참여와 같은 이벤트의 다른 당첨, 다른 이벤트 행은 그대로다")
    fun `deleteAllByParticipationIds - 지정한 참여의 당첨만 지운다`() {
        val (kept, removed) = target.winners
        assertThat(removed.winnerId).`as`("당첨 id와 참여 id가 같으면 두 id를 바꿔 지우는 실수를 잡지 못한다")
            .isNotEqualTo(removed.participationId)

        eventWinnerRepository.deleteAllByParticipationIds(listOf(EventParticipationId(removed.participationId)))
        flushAndClear()

        assertThat(rowIdsOf(target.id)).isEqualTo(targetBefore + (WINNER to listOf(kept.winnerId)))
        assertThat(rowIdsOf(other.id)).isEqualTo(otherBefore)
    }

    @Test
    @DisplayName("이미지 deleteAllByEventId - 그 이벤트의 이미지만 지우고, 다른 이벤트의 이미지와 두 이벤트의 다른 행은 그대로다")
    fun `이미지 deleteAllByEventId - 대상 이벤트의 이미지만 지운다`() {
        eventImageRepository.deleteAllByEventId(EventId(target.id))
        flushAndClear()

        assertThat(rowIdsOf(target.id)).isEqualTo(targetBefore + (IMAGE to emptyList()))
        assertThat(rowIdsOf(other.id)).isEqualTo(otherBefore)
    }

    @Test
    @DisplayName("deleteById - 벌크 JPQL로 그 이벤트 행만 지우고 참여·당첨·공지·이미지·출석·응모는 FK CASCADE로 함께 사라지며, 다른 이벤트 행은 그대로다")
    fun `deleteById - 대상 이벤트와 그 자식 행만 지운다`() {
        eventRepository.deleteById(EventId(target.id))
        flushAndClear()

        assertThat(rowIdsOf(target.id)).isEqualTo(EVENT_KEY_COLUMNS.mapValues { emptyList<Long>() })
        assertThat(rowIdsOf(other.id)).isEqualTo(otherBefore)
    }

    private fun readParticipationIds(eventId: Long): List<Long> {
        return eventParticipationRepository.findAllByEventId(EventId(eventId)).map { it.id.value }
    }

    private fun rowIdsOf(eventId: Long): Map<String, List<Long>> {
        return EVENT_KEY_COLUMNS.mapValues { (table, keyColumn) ->
            val sql = "SELECT id FROM $table WHERE $keyColumn = ? ORDER BY id"
            jdbcTemplate.queryForList(sql, Long::class.java, eventId).requireNoNulls()
        }
    }

    private fun seedEvent(slug: String, members: List<MemberJpaEntity>): SeededEvent {
        val event = saveEvent(slug)
        val winners = saveWinnersInReverseOrder(event, members)
        saveImagesAndAnnouncement(event, slug)
        members.forEach {
            eventAttendanceJpaRepository.save(
                EventAttendanceJpaEntity(eventId = event.id!!, memberId = it.id, attendanceDate = ATTENDED_ON)
            )
        }
        members.forEach { eventEntryJpaRepository.save(EventEntryJpaEntity(eventId = event.id!!, memberId = it.id)) }
        return SeededEvent(event.id!!, winners)
    }

    private fun saveEvent(slug: String): EventJpaEntity {
        return eventJpaRepository.save(
            EventJpaEntity(
                title = "$slug 이벤트",
                startedAt = STARTED_AT,
                expiredAt = EXPIRED_AT,
                status = EventStatusType.WINNER_SELECTED,
                thumbnailUrl = "https://example.com/$slug-thumbnail.jpg",
                type = EventType.ATTENDANCE
            )
        )
    }

    private fun saveWinnersInReverseOrder(event: EventJpaEntity, members: List<MemberJpaEntity>): List<SeededWinner> {
        val participations = members.map {
            eventParticipationJpaRepository.save(EventParticipationJpaEntity(memberId = it.id, event = event))
        }
        val winnerIds = participations.reversed()
            .map { eventWinnerJpaRepository.save(EventWinnerJpaEntity(event = event, participation = it)).id!! }
            .reversed()
        return participations.zip(winnerIds) { participation, winnerId -> SeededWinner(participation.id!!, winnerId) }
    }

    private fun saveImagesAndAnnouncement(event: EventJpaEntity, slug: String) {
        (0..1).forEach {
            eventImageJpaRepository.save(
                EventImageJpaEntity(url = "https://example.com/$slug-$it.jpg", orderIndex = it, event = event)
            )
        }
        eventWinnerAnnouncementJpaRepository.save(
            EventWinnerAnnouncementJpaEntity(
                event = event,
                title = "$slug 발표",
                content = "축하합니다",
                announcedAt = ANNOUNCED_ON
            )
        )
    }

    private fun saveMember(name: String): MemberJpaEntity {
        return createAndSaveMember(memberId = name, email = "$name@example.com", socialId = "$name-social")
    }

    private data class SeededEvent(val id: Long, val winners: List<SeededWinner>)

    private data class SeededWinner(val participationId: Long, val winnerId: Long)

    companion object {
        private const val PARTICIPATION = "event_participation"
        private const val WINNER = "event_winner"
        private const val IMAGE = "event_image"
        private val EVENT_KEY_COLUMNS = mapOf(
            "event" to "id",
            PARTICIPATION to "event_id",
            WINNER to "event_id",
            "event_winner_announcement" to "event_id",
            IMAGE to "event_id",
            "event_attendance" to "event_id",
            "event_entry" to "event_id"
        )
        private val STARTED_AT = LocalDateTime.of(2025, 1, 1, 0, 0)
        private val EXPIRED_AT = LocalDateTime.of(2025, 1, 31, 0, 0)
        private val ATTENDED_ON = LocalDate.of(2025, 1, 2)
        private val ANNOUNCED_ON = LocalDate.of(2025, 2, 1)
    }
}
