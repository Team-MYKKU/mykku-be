package com.example.mykku.event.adapter.output.persistence.entity

import com.example.mykku.common.adapter.persistence.BaseJpaEntity
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.event.domain.entity.EventEntry
import com.example.mykku.event.domain.vo.EventEntryId
import com.example.mykku.event.domain.vo.EventId
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table

@Entity
@Table(name = "event_entry")
class EventEntryJpaEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @Column(name = "event_id", nullable = false)
    val eventId: Long,

    @Column(name = "member_id")
    val memberId: Long?
) : BaseJpaEntity() {

    fun toDomain(): EventEntry {
        return EventEntry.reconstitute(
            id = EventEntryId.of(requirePersistedId(id, "EventEntryJpaEntity")),
            eventId = EventId.of(eventId),
            memberPk = memberId
        )
    }

    companion object {
        fun fromDomain(entry: EventEntry): EventEntryJpaEntity {
            return EventEntryJpaEntity(
                id = if (entry.id.value == 0L) null else entry.id.value,
                eventId = entry.eventId.value,
                memberId = entry.memberPk
            )
        }
    }
}
