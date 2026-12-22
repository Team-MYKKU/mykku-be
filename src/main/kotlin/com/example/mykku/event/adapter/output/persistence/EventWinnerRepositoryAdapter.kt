package com.example.mykku.event.adapter.output.persistence

import com.example.mykku.common.adapter.persistence.toCountMap
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventParticipationJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventWinnerJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventParticipationJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventWinnerJpaRepository
import com.example.mykku.event.application.port.output.EventWinnerRepository
import com.example.mykku.event.domain.entity.EventWinner
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventParticipationId
import com.example.mykku.event.domain.vo.EventWinnerId
import com.example.mykku.event.exception.EventException
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Repository

@Repository
class EventWinnerRepositoryAdapter(
    private val eventWinnerJpaRepository: EventWinnerJpaRepository,
    private val eventJpaRepository: EventJpaRepository,
    private val eventParticipationJpaRepository: EventParticipationJpaRepository
) : EventWinnerRepository {

    override fun saveAll(winners: List<EventWinner>): List<EventWinner> {
        if (winners.isEmpty()) return emptyList()

        val eventMap = eventJpaRepository.findAllById(winners.map { it.eventId.value }.distinct())
            .associateBy { it.id }
        val participationMap = eventParticipationJpaRepository
            .findAllByIdIn(winners.map { it.participationId.value }.distinct())
            .associateBy { it.id }

        val jpaEntities = winners.map { winner -> toJpaEntity(winner, eventMap, participationMap) }

        return eventWinnerJpaRepository.saveAll(jpaEntities).map { it.toDomain() }
    }

    override fun findById(id: EventWinnerId): EventWinner? {
        return eventWinnerJpaRepository.findById(id.value).orElse(null)?.toDomain()
    }

    override fun updateAcceptanceSpeech(id: EventWinnerId, speech: String): EventWinner {
        val jpaEntity = eventWinnerJpaRepository.findById(id.value)
            .orElseThrow { EventException.eventWinnerNotFound() }
        jpaEntity.updateAcceptanceSpeech(speech)
        return jpaEntity.toDomain()
    }

    private fun toJpaEntity(
        winner: EventWinner,
        eventMap: Map<Long?, EventJpaEntity>,
        participationMap: Map<Long?, EventParticipationJpaEntity>
    ): EventWinnerJpaEntity {
        val eventJpaEntity = eventMap[winner.eventId.value]
            ?: throw EventException.eventNotFound()
        val participationJpaEntity = participationMap[winner.participationId.value]
            ?: throw EventException.eventParticipationNotFound()
        return EventWinnerJpaEntity.fromDomain(winner, eventJpaEntity, participationJpaEntity)
    }

    override fun findByEventId(eventId: EventId): List<EventWinner> {
        return eventWinnerJpaRepository.findByEvent_Id(eventId.value).map { it.toDomain() }
    }

    override fun findByEventIdAndMemberId(eventId: EventId, memberPk: Long): EventWinner? {
        return eventWinnerJpaRepository.findByEventIdAndMemberId(eventId.value, memberPk)?.toDomain()
    }

    override fun findByMemberIdAndEventVisibilityIn(
        memberPk: Long,
        visibilities: Set<ContentVisibility>,
        pageable: Pageable
    ): Page<EventWinner> {
        return eventWinnerJpaRepository.findByMemberIdAndEventVisibilityIn(memberPk, visibilities, pageable)
            .map { it.toDomain() }
    }

    override fun findByMemberIdAndEventIds(memberPk: Long, eventIds: List<EventId>): List<EventWinner> {
        if (eventIds.isEmpty()) return emptyList()

        return eventWinnerJpaRepository.findByMemberIdAndEventIdIn(memberPk, eventIds.map { it.value })
            .map { it.toDomain() }
    }

    override fun deleteAllByParticipationIds(participationIds: List<EventParticipationId>) {
        if (participationIds.isEmpty()) return
        eventWinnerJpaRepository.deleteAllByParticipation_IdIn(participationIds.map { it.value })
        eventWinnerJpaRepository.flush()
    }

    override fun countByEventIds(eventIds: List<EventId>): Map<Long, Int> {
        if (eventIds.isEmpty()) return emptyMap()
        return eventWinnerJpaRepository.countGroupedByEventIdIn(eventIds.map { it.value }).toCountMap()
    }
}
