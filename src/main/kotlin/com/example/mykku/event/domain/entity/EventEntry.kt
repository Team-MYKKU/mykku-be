package com.example.mykku.event.domain.entity

import com.example.mykku.event.domain.vo.EventEntryId
import com.example.mykku.event.domain.vo.EventId

class EventEntry private constructor(
    val id: EventEntryId,
    val eventId: EventId,
    val memberPk: Long?
) {
    companion object {
        fun create(eventId: EventId, memberPk: Long): EventEntry {
            return EventEntry(EventEntryId(0L), eventId, memberPk)
        }

        fun reconstitute(id: EventEntryId, eventId: EventId, memberPk: Long?): EventEntry {
            return EventEntry(id, eventId, memberPk)
        }
    }
}
