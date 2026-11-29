package com.example.mykku.event.domain.entity

import com.example.mykku.event.domain.vo.EventEntryId
import com.example.mykku.event.domain.vo.EventId

class EventEntry private constructor(
    val id: EventEntryId,
    val eventId: EventId,
    val memberId: Long?
) {
    companion object {
        fun create(eventId: EventId, memberId: Long): EventEntry {
            return EventEntry(EventEntryId(0L), eventId, memberId)
        }

        fun reconstitute(id: EventEntryId, eventId: EventId, memberId: Long?): EventEntry {
            return EventEntry(id, eventId, memberId)
        }
    }
}
