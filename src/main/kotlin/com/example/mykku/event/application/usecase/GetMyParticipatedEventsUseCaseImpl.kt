package com.example.mykku.event.application.usecase

import com.example.mykku.event.application.dto.GetMyParticipatedEventsQuery
import com.example.mykku.event.application.dto.MyParticipatedEventResult
import com.example.mykku.event.application.dto.PagedMyParticipatedEventsResult
import com.example.mykku.event.application.port.input.GetMyParticipatedEventsUseCase
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.application.port.output.EventWinnerRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventWinnerStatus
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.exception.MemberException
import org.springframework.data.domain.Page
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDateTime

@Service
class GetMyParticipatedEventsUseCaseImpl(
    private val clock: Clock,
    private val eventRepository: EventRepository,
    private val eventWinnerRepository: EventWinnerRepository,
    private val memberRepository: MemberRepository
) : GetMyParticipatedEventsUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: GetMyParticipatedEventsQuery): PagedMyParticipatedEventsResult {
        val visibilities = query.scope.requireViewer().visibilities
        memberRepository.findById(MemberPk.of(query.memberPk)) ?: throw MemberException.memberNotFound()

        val eventPage = eventRepository.findParticipatedByMemberPk(query.memberPk, visibilities, query.pageable)

        val eventIds = eventPage.content.map { it.id }
        val wonEventIds = findWonEventIds(query.memberPk, eventIds)

        val now = LocalDateTime.now(clock)
        val results = eventPage.content.map { toResult(it, wonEventIds, now) }

        return toPagedResult(eventPage, results)
    }

    private fun findWonEventIds(memberPk: Long, eventIds: List<EventId>): Set<Long> {
        return eventWinnerRepository.findByMemberIdAndEventIds(memberPk, eventIds)
            .map { it.eventId.value }
            .toSet()
    }

    private fun toPagedResult(
        eventPage: Page<Event>,
        results: List<MyParticipatedEventResult>
    ): PagedMyParticipatedEventsResult {
        return PagedMyParticipatedEventsResult(
            content = results,
            page = eventPage.number,
            size = eventPage.size,
            totalElements = eventPage.totalElements,
            totalPages = eventPage.totalPages,
            isLast = eventPage.isLast
        )
    }

    private fun toResult(
        event: Event,
        wonEventIds: Set<Long>,
        now: LocalDateTime
    ): MyParticipatedEventResult {
        return MyParticipatedEventResult(
            id = event.id.value,
            title = event.title,
            startedAt = event.startedAt,
            expiredAt = event.expiredAt,
            status = event.resolveStatus(now),
            thumbnailUrl = event.thumbnailUrl,
            winnerStatus = resolveWinnerStatus(event, wonEventIds)
        )
    }

    private fun resolveWinnerStatus(event: Event, wonEventIds: Set<Long>): EventWinnerStatus {
        return when {
            wonEventIds.contains(event.id.value) -> EventWinnerStatus.WON
            event.status != EventStatusType.WINNER_SELECTED -> EventWinnerStatus.PENDING
            else -> EventWinnerStatus.LOST
        }
    }
}
