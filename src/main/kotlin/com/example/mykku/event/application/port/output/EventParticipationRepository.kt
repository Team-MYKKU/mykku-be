package com.example.mykku.event.application.port.output

import com.example.mykku.event.domain.entity.EventParticipation
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventParticipationId

interface EventParticipationRepository {
    fun save(participation: EventParticipation): EventParticipation
    fun findById(id: EventParticipationId): EventParticipation?
    fun findAllByIdIn(ids: List<EventParticipationId>): List<EventParticipation>
    fun findAllByEventId(eventId: EventId): List<EventParticipation>
    fun deleteAllByIdIn(ids: List<EventParticipationId>)
    fun countByEventIds(eventIds: List<EventId>): Map<Long, Int>
}
