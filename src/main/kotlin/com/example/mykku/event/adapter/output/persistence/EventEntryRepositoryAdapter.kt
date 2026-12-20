package com.example.mykku.event.adapter.output.persistence

import com.example.mykku.common.adapter.persistence.toCountMap
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.event.adapter.output.persistence.entity.EventEntryJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventEntryJpaRepository
import com.example.mykku.event.application.dto.EventEntrantItem
import com.example.mykku.event.application.port.output.EventEntryRepository
import com.example.mykku.event.domain.entity.EventEntry
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.exception.EventException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Repository

@Repository
class EventEntryRepositoryAdapter(
    private val eventEntryJpaRepository: EventEntryJpaRepository
) : EventEntryRepository {

    override fun save(entry: EventEntry): EventEntry {
        val entity = EventEntryJpaEntity.fromDomain(entry)
        try {
            return eventEntryJpaRepository.save(entity).toDomain()
        } catch (exception: DataIntegrityViolationException) {
            if (!EventUniqueKey.ENTRY.isViolatedBy(exception)) throw exception
            throw EventException.alreadyParticipated(exception)
        }
    }

    override fun existsByEventIdAndMemberId(eventId: EventId, memberPk: Long): Boolean {
        return eventEntryJpaRepository.existsByEventIdAndMemberId(eventId.value, memberPk)
    }

    override fun countByEventIds(eventIds: List<EventId>): Map<Long, Int> {
        if (eventIds.isEmpty()) return emptyMap()
        return eventEntryJpaRepository.countGroupedByEventIdIn(eventIds.map { it.value }).toCountMap()
    }

    override fun findEntrantMemberIds(eventId: EventId): List<Long> {
        return eventEntryJpaRepository.findEntrantMemberIds(eventId.value)
    }

    override fun findEntrants(eventId: EventId, pageable: Pageable): Page<EventEntrantItem> {
        return eventEntryJpaRepository.findByEventIdOrderByIdAsc(eventId.value, pageable)
            .map {
                EventEntrantItem(
                    entryId = requirePersistedId(it.id, "EventEntryJpaEntity"),
                    memberPk = it.memberId,
                    enteredAt = it.createdAt
                )
            }
    }
}
