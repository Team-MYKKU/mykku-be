package com.example.mykku.event.domain.entity

import com.example.mykku.common.time.DomainClock
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventParticipationId
import com.example.mykku.event.domain.vo.EventWinnerId
import java.time.LocalDateTime

class EventWinner private constructor(
    val id: EventWinnerId,
    val eventId: EventId,
    val participationId: EventParticipationId,
    private var _acceptanceSpeech: String,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {
    val acceptanceSpeech: String
        get() = _acceptanceSpeech

    fun updateAcceptanceSpeech(speech: String) {
        _acceptanceSpeech = speech
    }

    companion object {
        fun create(
            eventId: EventId,
            participationId: EventParticipationId
        ): EventWinner {
            val now = DomainClock.now()
            return EventWinner(
                id = EventWinnerId(0),
                eventId = eventId,
                participationId = participationId,
                _acceptanceSpeech = "",
                createdAt = now,
                updatedAt = now
            )
        }

        fun reconstitute(
            id: EventWinnerId,
            eventId: EventId,
            participationId: EventParticipationId,
            acceptanceSpeech: String,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): EventWinner {
            return EventWinner(
                id = id,
                eventId = eventId,
                participationId = participationId,
                _acceptanceSpeech = acceptanceSpeech,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }
    }
}
