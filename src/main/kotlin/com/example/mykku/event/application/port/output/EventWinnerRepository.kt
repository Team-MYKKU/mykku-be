package com.example.mykku.event.application.port.output

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.event.domain.entity.EventWinner
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventParticipationId
import com.example.mykku.event.domain.vo.EventWinnerId
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable

interface EventWinnerRepository {
    fun saveAll(winners: List<EventWinner>): List<EventWinner>
    fun findById(id: EventWinnerId): EventWinner?
    fun updateAcceptanceSpeech(id: EventWinnerId, speech: String): EventWinner
    fun findByEventId(eventId: EventId): List<EventWinner>
    fun findByEventIdAndMemberId(eventId: EventId, memberPk: Long): EventWinner?
    fun findByMemberIdAndEventVisibilityIn(
        memberPk: Long,
        visibilities: Set<ContentVisibility>,
        pageable: Pageable
    ): Page<EventWinner>
    fun findByMemberIdAndEventIds(memberPk: Long, eventIds: List<EventId>): List<EventWinner>
    fun deleteAllByParticipationIds(participationIds: List<EventParticipationId>)
    fun countByEventIds(eventIds: List<EventId>): Map<Long, Int>
}
