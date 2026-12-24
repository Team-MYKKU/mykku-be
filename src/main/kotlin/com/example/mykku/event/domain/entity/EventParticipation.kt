package com.example.mykku.event.domain.entity

import com.example.mykku.common.time.DomainClock
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventParticipationId
import java.time.LocalDateTime

class EventParticipation private constructor(
    val id: EventParticipationId,
    val eventId: EventId,
    val memberPk: Long?,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {
    fun isOwnedBy(memberPk: Long): Boolean = this.memberPk == memberPk

    companion object {
        fun create(
            eventId: EventId,
            memberPk: Long
        ): EventParticipation {
            val now = DomainClock.now()
            return EventParticipation(
                id = EventParticipationId(0),
                eventId = eventId,
                memberPk = memberPk,
                createdAt = now,
                updatedAt = now
            )
        }

        fun reconstitute(
            id: EventParticipationId,
            eventId: EventId,
            memberPk: Long?,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): EventParticipation {
            return EventParticipation(
                id = id,
                eventId = eventId,
                memberPk = memberPk,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }
    }
}
