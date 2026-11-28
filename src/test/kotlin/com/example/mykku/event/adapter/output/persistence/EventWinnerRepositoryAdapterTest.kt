package com.example.mykku.event.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventParticipationJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventWinnerJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventParticipationJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventWinnerJpaRepository
import com.example.mykku.event.application.port.output.EventWinnerRepository
import com.example.mykku.event.domain.entity.EventWinner
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventParticipationId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("EventWinnerRepositoryAdapter 통합 테스트")
class EventWinnerRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var eventWinnerRepository: EventWinnerRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var eventParticipationJpaRepository: EventParticipationJpaRepository

    @Autowired
    private lateinit var eventWinnerJpaRepository: EventWinnerJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Nested
    @DisplayName("save 메서드")
    inner class SaveTest {

        @Test
        @DisplayName("이벤트 당첨자를 저장할 수 있다")
        fun saveEventWinner() {
            val member = createAndSaveMember()
            val event = createAndSaveEvent()
            val participation = createAndSaveParticipation(event, member)

            val winner = EventWinner.create(
                eventId = EventId(event.id!!),
                participationId = EventParticipationId(participation.id!!)
            )

            val saved = eventWinnerRepository.save(winner)

            assertThat(saved.id.value).isGreaterThan(0)
            assertThat(saved.eventId.value).isEqualTo(event.id)
            assertThat(saved.participationId.value).isEqualTo(participation.id)
        }

        @Test
        @DisplayName("존재하지 않는 이벤트에 당첨자 저장시 예외가 발생한다")
        fun saveWinnerWithInvalidEvent() {
            val member = createAndSaveMember()
            val event = createAndSaveEvent()
            val participation = createAndSaveParticipation(event, member)

            val winner = EventWinner.create(
                eventId = EventId(999999L),
                participationId = EventParticipationId(participation.id!!)
            )

            assertThatThrownBy { eventWinnerRepository.save(winner) }
                .isInstanceOf(EventException::class.java)
                .extracting("errorCode")
                .isEqualTo(EventErrorCode.EVENT_NOT_FOUND)
        }

        @Test
        @DisplayName("존재하지 않는 참여에 당첨자 저장시 예외가 발생한다")
        fun saveWinnerWithInvalidParticipation() {
            val event = createAndSaveEvent()

            val winner = EventWinner.create(
                eventId = EventId(event.id!!),
                participationId = EventParticipationId(999999L)
            )

            assertThatThrownBy { eventWinnerRepository.save(winner) }
                .isInstanceOf(EventException::class.java)
                .extracting("errorCode")
                .isEqualTo(EventErrorCode.EVENT_PARTICIPATION_NOT_FOUND)
        }
    }

    @Nested
    @DisplayName("saveAll 메서드")
    inner class SaveAllTest {

        @Test
        @DisplayName("여러 당첨자를 한번에 저장할 수 있다")
        fun saveAllWinners() {
            val member1 = createAndSaveMember(memberId = "member1")
            val member2 = createAndSaveMember(memberId = "member2", email = "m2@example.com", socialId = "22222")
            val event = createAndSaveEvent()
            val participation1 = createAndSaveParticipation(event, member1)
            val participation2 = createAndSaveParticipation(event, member2)

            val winners = listOf(
                EventWinner.create(EventId(event.id!!), EventParticipationId(participation1.id!!)),
                EventWinner.create(EventId(event.id!!), EventParticipationId(participation2.id!!))
            )

            val savedWinners = eventWinnerRepository.saveAll(winners)

            assertThat(savedWinners).hasSize(2)
        }

        @Test
        @DisplayName("빈 리스트로 저장하면 빈 리스트를 반환한다")
        fun saveAllEmptyList() {
            val savedWinners = eventWinnerRepository.saveAll(emptyList())

            assertThat(savedWinners).isEmpty()
        }
    }

    @Nested
    @DisplayName("findByEventId 메서드")
    inner class FindByEventIdTest {

        @Test
        @DisplayName("이벤트 ID로 당첨자 목록을 조회할 수 있다")
        fun findByEventId() {
            val member = createAndSaveMember()
            val event = createAndSaveEvent()
            val participation = createAndSaveParticipation(event, member)
            createAndSaveWinner(event, participation)

            val winners = eventWinnerRepository.findByEventId(EventId(event.id!!))

            assertThat(winners).hasSize(1)
        }

        @Test
        @DisplayName("존재하지 않는 이벤트 ID로 조회하면 빈 리스트를 반환한다")
        fun findByEventIdNotFound() {
            val winners = eventWinnerRepository.findByEventId(EventId(999999L))

            assertThat(winners).isEmpty()
        }
    }

    @Nested
    @DisplayName("findByEventIdAndMemberId 메서드")
    inner class FindByEventIdAndMemberIdTest {

        @Test
        @DisplayName("당첨된 회원은 당첨 정보를 조회할 수 있다")
        fun findWinner() {
            val member = createAndSaveMember()
            val event = createAndSaveEvent()
            val participation = createAndSaveParticipation(event, member)
            createAndSaveWinner(event, participation)

            val winner = eventWinnerRepository.findByEventIdAndMemberId(EventId(event.id!!), member.id)

            assertThat(winner).isNotNull
            assertThat(winner!!.eventId.value).isEqualTo(event.id)
        }

        @Test
        @DisplayName("당첨되지 않은 회원은 null을 반환한다")
        fun findNotWinner() {
            val member = createAndSaveMember()
            val event = createAndSaveEvent()
            createAndSaveParticipation(event, member)

            val winner = eventWinnerRepository.findByEventIdAndMemberId(EventId(event.id!!), member.id)

            assertThat(winner).isNull()
        }
    }

    @Nested
    @DisplayName("findByMemberId 메서드")
    inner class FindByMemberIdTest {

        @Test
        @DisplayName("회원이 당첨된 이벤트 목록을 페이징 조회한다")
        fun findByMemberId() {
            val member = createAndSaveMember()
            val event1 = createAndSaveEvent()
            val event2 = createAndSaveEvent()
            createAndSaveWinner(event1, createAndSaveParticipation(event1, member))
            createAndSaveWinner(event2, createAndSaveParticipation(event2, member))

            val page = eventWinnerRepository.findByMemberId(member.id, PageRequest.of(0, 10))

            assertThat(page.content).hasSize(2)
            assertThat(page.totalElements).isEqualTo(2)
        }

        @Test
        @DisplayName("같은 이벤트·다른 이벤트의 다른 회원 당첨은 빼고 회원의 당첨만 당첨 기록 생성 시각 최신순으로 조회한다")
        fun findByMemberIdExcludesOtherMembersLatestFirst() {
            val awards = createMixedAwards()

            val page = eventWinnerRepository.findByMemberId(awards.member.id, PageRequest.of(0, 10))

            assertThat(page.content.map { it.id.value }).containsExactlyElementsOf(awards.memberWinIdsLatestFirst())
            assertThat(page.content.map { it.createdAt }).containsExactly(wonAt(4), wonAt(2), wonAt(1))
            assertThat(page.totalElements).isEqualTo(3)
        }

        @Test
        @DisplayName("한 건씩 나눠 조회하면 페이지마다 최신순으로 한 건이고 totalElements·isLast는 회원의 당첨 수 기준이다")
        fun findByMemberIdOnePerPage() {
            val awards = createMixedAwards()

            val pages = (0..2).map { eventWinnerRepository.findByMemberId(awards.member.id, PageRequest.of(it, 1)) }

            assertThat(pages.map { page -> page.content.map { it.id.value } })
                .containsExactlyElementsOf(awards.memberWinIdsLatestFirst().map { listOf(it) })
            assertThat(pages.map { it.totalElements to it.totalPages }).containsOnly(3L to 3)
            assertThat(pages.map { it.isLast }).containsExactly(false, false, true)
        }
    }

    @Nested
    @DisplayName("findByMemberIdAndEventIds 메서드")
    inner class FindByMemberIdAndEventIdsTest {

        @Test
        @DisplayName("회원 ID와 이벤트 ID 목록으로 당첨 목록을 조회한다")
        fun findByMemberIdAndEventIds() {
            val member = createAndSaveMember()
            val event = createAndSaveEvent()
            createAndSaveWinner(event, createAndSaveParticipation(event, member))

            val winners = eventWinnerRepository.findByMemberIdAndEventIds(member.id, listOf(EventId(event.id!!)))

            assertThat(winners).hasSize(1)
        }

        @Test
        @DisplayName("빈 이벤트 ID 목록으로 조회하면 빈 리스트를 반환한다")
        fun findByMemberIdAndEventIdsEmpty() {
            val member = createAndSaveMember()

            val winners = eventWinnerRepository.findByMemberIdAndEventIds(member.id, emptyList())

            assertThat(winners).isEmpty()
        }

        @Test
        @DisplayName("같은 이벤트·다른 이벤트의 다른 회원 당첨과 요청하지 않은 이벤트의 당첨은 빼고 조회한다")
        fun findByMemberIdAndEventIdsExcludesOtherMembers() {
            val awards = createMixedAwards()
            val (_, sharedWin, oldestWin) = awards.memberWinsLatestFirst
            val eventIds = listOf(sharedWin.event, oldestWin.event, awards.otherOnlyEvent).map { EventId(it.id!!) }

            val winners = eventWinnerRepository.findByMemberIdAndEventIds(awards.member.id, eventIds)

            assertThat(winners.map { it.id.value }).containsExactlyInAnyOrder(sharedWin.id!!, oldestWin.id!!)
        }
    }

    @Nested
    @DisplayName("deleteAllByEventId 메서드")
    inner class DeleteAllByEventIdTest {

        @Test
        @DisplayName("이벤트의 모든 당첨자를 삭제할 수 있다")
        fun deleteAllByEventId() {
            val member = createAndSaveMember()
            val event = createAndSaveEvent()
            createAndSaveWinner(event, createAndSaveParticipation(event, member))

            eventWinnerRepository.deleteAllByEventId(EventId(event.id!!))

            assertThat(eventWinnerRepository.findByEventId(EventId(event.id!!))).isEmpty()
        }

        @Test
        @DisplayName("존재하지 않는 이벤트 ID로 삭제해도 예외가 발생하지 않는다")
        fun deleteAllByEventIdNotFound() {
            eventWinnerRepository.deleteAllByEventId(EventId(999999L))
        }
    }

    private fun createAndSaveEvent(title: String = "테스트 이벤트"): EventJpaEntity {
        val event = EventJpaEntity(
            title = title,
            description = "테스트 이벤트 설명",
            startedAt = LocalDateTime.now().minusDays(7),
            expiredAt = LocalDateTime.now().minusDays(1),
            status = EventStatusType.ACTIVE,
            thumbnailUrl = "https://example.com/thumbnail.jpg"
        )
        return eventJpaRepository.save(event)
    }

    private fun createAndSaveParticipation(
        event: EventJpaEntity,
        member: MemberJpaEntity
    ): EventParticipationJpaEntity {
        return eventParticipationJpaRepository.save(
            EventParticipationJpaEntity(member = member, event = event)
        )
    }

    private fun createAndSaveWinner(
        event: EventJpaEntity,
        participation: EventParticipationJpaEntity
    ): EventWinnerJpaEntity {
        return eventWinnerJpaRepository.save(
            EventWinnerJpaEntity(event = event, participation = participation)
        )
    }

    private fun createMixedAwards(): MixedAwards {
        val other = createAndSaveMember(
            memberId = "othermember",
            nickname = "다른유저",
            email = "other@example.com",
            socialId = "67890"
        )
        val member = createAndSaveMember()
        val events = (1..4).map { createAndSaveSelectedEvent("이벤트$it") }
        val otherShared = win(events[0], other)
        val mineShared = win(events[0], member)
        val mineOldest = win(events[1], member)
        val otherOnly = win(events[3], other)
        val mineLatest = win(events[2], member)
        setWonAt(listOf(otherShared to 5L, mineShared to 2L, mineOldest to 1L, otherOnly to 3L, mineLatest to 4L))
        return MixedAwards(member, events[3], listOf(mineLatest, mineShared, mineOldest))
    }

    private fun createAndSaveSelectedEvent(title: String): EventJpaEntity {
        return eventJpaRepository.save(
            EventJpaEntity(
                title = title,
                startedAt = LocalDateTime.of(2026, 1, 1, 0, 0),
                expiredAt = LocalDateTime.of(2026, 1, 31, 23, 59, 59),
                status = EventStatusType.WINNER_SELECTED,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
    }

    private fun win(event: EventJpaEntity, member: MemberJpaEntity): EventWinnerJpaEntity {
        return createAndSaveWinner(event, createAndSaveParticipation(event, member))
    }

    private fun setWonAt(winners: List<Pair<EventWinnerJpaEntity, Long>>) {
        val updatedRows = winners.map { (winner, hours) ->
            jdbcTemplate.update(UPDATE_WON_AT, wonAt(hours), winner.id)
        }
        assertThat(updatedRows).containsOnly(1)
        flushAndClear()
    }

    private fun wonAt(hours: Long): LocalDateTime = BASE_TIME.plusHours(hours)

    private data class MixedAwards(
        val member: MemberJpaEntity,
        val otherOnlyEvent: EventJpaEntity,
        val memberWinsLatestFirst: List<EventWinnerJpaEntity>
    ) {
        fun memberWinIdsLatestFirst(): List<Long> = memberWinsLatestFirst.map { it.id!! }
    }

    private companion object {
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 2, 1, 9, 0)
        const val UPDATE_WON_AT = "UPDATE event_winner SET created_at = ? WHERE id = ?"
    }
}
