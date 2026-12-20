package com.example.mykku.contest.adapter.output.persistence.repository

import com.example.mykku.common.adapter.persistence.IdCountRow
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface ContestParticipationJpaRepository : JpaRepository<ContestParticipationJpaEntity, Long> {
    fun existsByMember_IdAndContest_IdAndFeed_Id(memberId: Long, contestId: Long, feedId: Long): Boolean
    fun findByContest_Id(contestId: Long, pageable: Pageable): Page<ContestParticipationJpaEntity>
    @Query(
        value = "SELECT c FROM ContestParticipationJpaEntity cp JOIN cp.contest c " +
            "WHERE cp.member.id = :memberId AND c.visibility IN :visibilities ORDER BY cp.createdAt DESC",
        countQuery = "SELECT COUNT(cp) FROM ContestParticipationJpaEntity cp LEFT JOIN cp.contest c " +
            "WHERE cp.member.id = :memberId AND (c.visibility IS NULL OR c.visibility IN :visibilities)"
    )
    fun findContestsByMemberIdAndVisibilityIn(
        @Param("memberId") memberId: Long,
        @Param("visibilities") visibilities: Collection<ContentVisibility>,
        pageable: Pageable
    ): Page<ContestJpaEntity>

    fun findByFeed_Id(feedId: Long): List<ContestParticipationJpaEntity>
    fun findAllByIdIn(ids: List<Long>): List<ContestParticipationJpaEntity>

    @Query(
        "SELECT p.contest.id AS entityId, COUNT(p) AS countValue FROM ContestParticipationJpaEntity p " +
            "WHERE p.contest.id IN :contestIds GROUP BY p.contest.id"
    )
    fun countGroupedByContestIdIn(@Param("contestIds") contestIds: List<Long>): List<IdCountRow>
}
