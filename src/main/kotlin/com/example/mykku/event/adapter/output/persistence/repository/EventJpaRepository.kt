package com.example.mykku.event.adapter.output.persistence.repository

import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.domain.vo.EventStatusType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

private const val PARTICIPATED_EVENTS = """
    FROM event e
    JOIN (
        SELECT records.event_id, MAX(records.created_at) AS participated_at
        FROM (
            SELECT event_id, created_at FROM event_participation WHERE member_id = :memberId
            UNION ALL
            SELECT event_id, created_at FROM event_entry WHERE member_id = :memberId
            UNION ALL
            SELECT event_id, created_at FROM event_attendance WHERE member_id = :memberId
        ) records
        GROUP BY records.event_id
    ) participated ON participated.event_id = e.id
"""

private const val COUNT_PARTICIPATED_EVENTS = """
    SELECT COUNT(*) FROM (
        SELECT event_id FROM event_participation WHERE member_id = :memberId
        UNION
        SELECT event_id FROM event_entry WHERE member_id = :memberId
        UNION
        SELECT event_id FROM event_attendance WHERE member_id = :memberId
    ) participated
"""

@Repository
interface EventJpaRepository : JpaRepository<EventJpaEntity, Long> {
    fun findByExpiredAtAfterOrderByCreatedAtDesc(dateTime: LocalDateTime, pageable: Pageable): Page<EventJpaEntity>

    fun findByExpiredAtAfterOrderByCreatedAtAsc(dateTime: LocalDateTime, pageable: Pageable): Page<EventJpaEntity>

    fun findByExpiredAtLessThanEqualOrderByCreatedAtDesc(
        dateTime: LocalDateTime,
        pageable: Pageable
    ): Page<EventJpaEntity>

    fun findAllByOrderByCreatedAtDesc(pageable: Pageable): Page<EventJpaEntity>

    fun findByStatusOrderByCreatedAtDesc(status: EventStatusType, pageable: Pageable): Page<EventJpaEntity>

    fun findByExpiredAtLessThanEqualAndStatusNotOrderByCreatedAtDesc(
        dateTime: LocalDateTime,
        status: EventStatusType,
        pageable: Pageable
    ): Page<EventJpaEntity>

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM EventJpaEntity e WHERE e.id = :id")
    fun deleteEventById(@Param("id") id: Long): Int

    @Query("SELECT e.id AS id, e.type AS type FROM EventJpaEntity e WHERE e.id IN :ids")
    fun findTypesByIdIn(@Param("ids") ids: List<Long>): List<EventTypeRow>

    @Query(
        value = "SELECT e.* $PARTICIPATED_EVENTS ORDER BY participated.participated_at DESC, e.id ASC",
        countQuery = COUNT_PARTICIPATED_EVENTS,
        nativeQuery = true
    )
    fun findParticipatedByMemberPk(@Param("memberId") memberPk: Long, pageable: Pageable): Page<EventJpaEntity>
}
