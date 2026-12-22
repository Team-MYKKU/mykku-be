package com.example.mykku.event.adapter.output.persistence.entity

import com.example.mykku.common.adapter.persistence.BaseJpaEntity
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.time.DomainClock
import com.example.mykku.event.domain.entity.EventWinner
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventParticipationId
import com.example.mykku.event.domain.vo.EventWinnerId
import com.example.mykku.event.policy.EventLimits
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.DynamicUpdate

@Entity
@DynamicUpdate
@Table(name = "event_winner")
class EventWinnerJpaEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id")
    val event: EventJpaEntity,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "participation_id")
    val participation: EventParticipationJpaEntity,

    @Column(name = "acceptance_speech", length = EventLimits.ACCEPTANCE_SPEECH_MAX_LENGTH)
    var acceptanceSpeech: String = ""
) : BaseJpaEntity() {

    fun toDomain(): EventWinner {
        return EventWinner.reconstitute(
            id = EventWinnerId.of(requirePersistedId(id, "EventWinnerJpaEntity")),
            eventId = EventId.of(requirePersistedId(event.id, "EventJpaEntity")),
            participationId = EventParticipationId.of(
                requirePersistedId(participation.id, "EventParticipationJpaEntity")
            ),
            acceptanceSpeech = acceptanceSpeech,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    fun updateAcceptanceSpeech(speech: String) {
        this.acceptanceSpeech = speech
        this.updatedAt = DomainClock.now()
    }

    companion object {
        fun fromDomain(
            winner: EventWinner,
            eventJpaEntity: EventJpaEntity,
            participationJpaEntity: EventParticipationJpaEntity
        ): EventWinnerJpaEntity {
            return EventWinnerJpaEntity(
                id = if (winner.id.value == 0L) null else winner.id.value,
                event = eventJpaEntity,
                participation = participationJpaEntity,
                acceptanceSpeech = winner.acceptanceSpeech
            )
        }
    }
}
