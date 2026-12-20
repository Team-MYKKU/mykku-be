package com.example.mykku.event.application.usecase

import com.example.mykku.event.application.dto.EventWinnerSelectionResult
import com.example.mykku.event.application.dto.GetEventWinnerSelectionQuery
import com.example.mykku.event.application.port.input.GetEventWinnerSelectionUseCase
import com.example.mykku.event.application.port.output.EventEntryRepository
import com.example.mykku.event.application.port.output.EventParticipationRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.application.port.output.EventWinnerRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.entity.EventWinner
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDateTime

@Service
class GetEventWinnerSelectionUseCaseImpl(
    private val clock: Clock,
    private val eventRepository: EventRepository,
    private val eventWinnerRepository: EventWinnerRepository,
    private val eventParticipationRepository: EventParticipationRepository,
    private val memberRepository: MemberRepository,
    private val eventEntryRepository: EventEntryRepository
) : GetEventWinnerSelectionUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: GetEventWinnerSelectionQuery): EventWinnerSelectionResult {
        val event = eventRepository.findById(EventId.of(query.eventId))
            ?: throw EventException.eventNotFound()
        val winners = eventWinnerRepository.findByEventId(event.id).sortedBy { it.id.value }
        val winnerMemberIds = findWinnerMemberIds(winners)
        return toResult(event, winnerMemberIds, winners.size - winnerMemberIds.size)
    }

    private fun toResult(
        event: Event,
        winnerMemberIds: List<String>,
        withdrawnWinnerCount: Int
    ): EventWinnerSelectionResult {
        val now = LocalDateTime.now(clock)
        return EventWinnerSelectionResult(
            eventId = event.id.value,
            title = event.title,
            startedAt = event.startedAt,
            expiredAt = event.expiredAt,
            status = event.resolveStatus(now),
            winnerSelectable = event.isExpired(now),
            winnerMemberIds = winnerMemberIds,
            withdrawnWinnerCount = withdrawnWinnerCount,
            type = event.type,
            entrantCount = countEntrants(event)
        )
    }

    private fun countEntrants(event: Event): Int {
        if (event.type != EventType.ENTRY) return 0
        return eventEntryRepository.countByEventIds(listOf(event.id))[event.id.value] ?: 0
    }

    private fun findWinnerMemberIds(winners: List<EventWinner>): List<String> {
        val participationsById = eventParticipationRepository.findAllByIdIn(winners.map { it.participationId })
            .associateBy { it.id }
        val memberPks = winners.mapNotNull { participationsById[it.participationId]?.memberPk }
        val membersByPk = memberRepository.findByIds(memberPks.map { MemberPk.of(it) })
            .associateBy { it.id.value }
        return memberPks.mapNotNull { membersByPk[it]?.memberId }
    }
}
