package com.example.mykku.event.application.port.output

import com.example.mykku.event.domain.entity.EventWinner
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventParticipationId
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable

interface EventWinnerRepository {
    fun saveAll(winners: List<EventWinner>): List<EventWinner>
    fun findByEventId(eventId: EventId): List<EventWinner>
    fun findByEventIdAndMemberId(eventId: EventId, memberPk: Long): EventWinner?
    fun findByMemberId(memberPk: Long, pageable: Pageable): Page<EventWinner>
    fun findByMemberIdAndEventIds(memberPk: Long, eventIds: List<EventId>): List<EventWinner>
    fun deleteAllByParticipationIds(participationIds: List<EventParticipationId>)
    fun countByEventIds(eventIds: List<EventId>): Map<Long, Int>
}
