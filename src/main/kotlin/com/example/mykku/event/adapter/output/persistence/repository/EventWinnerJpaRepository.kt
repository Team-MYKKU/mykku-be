package com.example.mykku.event.adapter.output.persistence.repository

import com.example.mykku.common.adapter.persistence.IdCountRow
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.event.adapter.output.persistence.entity.EventWinnerJpaEntity
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface EventWinnerJpaRepository : JpaRepository<EventWinnerJpaEntity, Long> {
    fun findByEvent_Id(eventId: Long): List<EventWinnerJpaEntity>
    fun deleteAllByParticipation_IdIn(participationIds: List<Long>)
    @Query(
        "SELECT w FROM EventWinnerJpaEntity w " +
            "JOIN w.participation p " +
            "WHERE w.event.id = :eventId AND p.memberId = :memberId"
    )
    fun findByEventIdAndMemberId(
        @Param("eventId") eventId: Long,
        @Param("memberId") memberId: Long
    ): EventWinnerJpaEntity?

    @Query(
        "SELECT w FROM EventWinnerJpaEntity w " +
            "JOIN w.participation p " +
            "LEFT JOIN w.event e " +
            "WHERE p.memberId = :memberId AND (e.visibility IS NULL OR e.visibility IN :visibilities) " +
            "ORDER BY w.createdAt DESC"
    )
    fun findByMemberIdAndEventVisibilityIn(
        @Param("memberId") memberId: Long,
        @Param("visibilities") visibilities: Collection<ContentVisibility>,
        pageable: Pageable
    ): Page<EventWinnerJpaEntity>

    @Query(
        "SELECT w FROM EventWinnerJpaEntity w " +
            "JOIN w.participation p " +
            "WHERE p.memberId = :memberId AND w.event.id IN :eventIds"
    )
    fun findByMemberIdAndEventIdIn(
        @Param("memberId") memberId: Long,
        @Param("eventIds") eventIds: List<Long>
    ): List<EventWinnerJpaEntity>

    @Query(
        "SELECT w.event.id AS entityId, COUNT(w) AS countValue FROM EventWinnerJpaEntity w " +
            "WHERE w.event.id IN :eventIds GROUP BY w.event.id"
    )
    fun countGroupedByEventIdIn(@Param("eventIds") eventIds: List<Long>): List<IdCountRow>
}
