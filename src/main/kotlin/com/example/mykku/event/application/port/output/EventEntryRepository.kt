package com.example.mykku.event.application.port.output

import com.example.mykku.event.application.dto.EventEntrantItem
import com.example.mykku.event.domain.entity.EventEntry
import com.example.mykku.event.domain.vo.EventId
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable

interface EventEntryRepository {
    fun save(entry: EventEntry): EventEntry
    fun existsByEventIdAndMemberId(eventId: EventId, memberId: Long): Boolean
    fun countByEventIds(eventIds: List<EventId>): Map<Long, Int>
    fun findEntrantMemberIds(eventId: EventId): List<Long>
    fun findEntrants(eventId: EventId, pageable: Pageable): Page<EventEntrantItem>
}
