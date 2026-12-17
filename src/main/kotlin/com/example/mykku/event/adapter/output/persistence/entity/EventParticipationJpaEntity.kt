package com.example.mykku.event.adapter.output.persistence.entity

import com.example.mykku.common.adapter.persistence.BaseJpaEntity
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.event.domain.entity.EventParticipation
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventParticipationId
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table

@Entity
@Table(name = "event_participation")
class EventParticipationJpaEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @Column(name = "member_id")
    val memberId: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id")
    val event: EventJpaEntity
) : BaseJpaEntity() {

    fun toDomain(): EventParticipation {
        return EventParticipation.reconstitute(
            id = EventParticipationId.of(requirePersistedId(id, "EventParticipationJpaEntity")),
            eventId = EventId.of(requirePersistedId(event.id, "EventJpaEntity")),
            memberId = memberId,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    companion object {
        fun fromDomain(
            participation: EventParticipation,
            eventJpaEntity: EventJpaEntity
        ): EventParticipationJpaEntity {
            return EventParticipationJpaEntity(
                id = if (participation.id.value == 0L) null else participation.id.value,
                memberId = participation.memberId,
                event = eventJpaEntity
            )
        }
    }
}
