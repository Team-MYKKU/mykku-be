package com.example.mykku.event.adapter.output.persistence.repository

import com.example.mykku.common.adapter.persistence.IdCountRow
import com.example.mykku.event.adapter.output.persistence.entity.EventEntryJpaEntity
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface EventEntryJpaRepository : JpaRepository<EventEntryJpaEntity, Long> {
    fun existsByEventIdAndMemberId(eventId: Long, memberId: Long): Boolean

    @Query(
        "SELECT e.eventId AS entityId, COUNT(e) AS countValue FROM EventEntryJpaEntity e " +
            "WHERE e.eventId IN :eventIds GROUP BY e.eventId"
    )
    fun countGroupedByEventIdIn(@Param("eventIds") eventIds: List<Long>): List<IdCountRow>

    @Query(
        "SELECT e.memberId FROM EventEntryJpaEntity e " +
            "WHERE e.eventId = :eventId AND e.memberId IS NOT NULL ORDER BY e.id"
    )
    fun findEntrantMemberIds(@Param("eventId") eventId: Long): List<Long>

    fun findByEventIdOrderByIdAsc(eventId: Long, pageable: Pageable): Page<EventEntryJpaEntity>
}
