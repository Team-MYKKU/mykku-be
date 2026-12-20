package com.example.mykku.contest.adapter.output.persistence.repository

import com.example.mykku.common.adapter.persistence.IdCountRow
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.adapter.output.persistence.entity.ContestWinnerJpaEntity
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface ContestWinnerJpaRepository : JpaRepository<ContestWinnerJpaEntity, Long> {
    fun findByContest_Id(contestId: Long): List<ContestWinnerJpaEntity>
    fun findByContest_IdIn(contestIds: List<Long>): List<ContestWinnerJpaEntity>
    fun findByParticipation_IdIn(participationIds: List<Long>): List<ContestWinnerJpaEntity>
    fun deleteAllByParticipation_IdIn(participationIds: List<Long>)

    @Query(
        "SELECT w FROM ContestWinnerJpaEntity w " +
        "JOIN w.participation p " +
        "WHERE w.contest.id = :contestId AND p.member.id = :memberId"
    )
    fun findByContestIdAndMemberId(
        @Param("contestId") contestId: Long,
        @Param("memberId") memberId: Long
    ): ContestWinnerJpaEntity?

    @Query(
        "SELECT w FROM ContestWinnerJpaEntity w " +
        "JOIN w.participation p " +
        "LEFT JOIN w.contest c " +
        "WHERE p.member.id = :memberId AND (c.visibility IS NULL OR c.visibility IN :visibilities) " +
        "ORDER BY w.createdAt DESC"
    )
    fun findByMemberIdAndContestVisibilityIn(
        @Param("memberId") memberId: Long,
        @Param("visibilities") visibilities: Collection<ContentVisibility>,
        pageable: Pageable
    ): Page<ContestWinnerJpaEntity>

    @Query(
        "SELECT w FROM ContestWinnerJpaEntity w " +
        "JOIN w.participation p " +
        "LEFT JOIN w.contest c " +
        "WHERE p.member.id = :memberId AND (c.visibility IS NULL OR c.visibility IN :visibilities) " +
        "ORDER BY w.createdAt DESC"
    )
    fun findAllByMemberIdAndContestVisibilityIn(
        @Param("memberId") memberId: Long,
        @Param("visibilities") visibilities: Collection<ContentVisibility>
    ): List<ContestWinnerJpaEntity>

    @Query(
        "SELECT w FROM ContestWinnerJpaEntity w " +
        "JOIN w.participation p " +
        "WHERE p.member.id = :memberId AND w.contest.id IN :contestIds"
    )
    fun findByMemberIdAndContestIdIn(
        @Param("memberId") memberId: Long,
        @Param("contestIds") contestIds: List<Long>
    ): List<ContestWinnerJpaEntity>

    @Query(
        "SELECT w.contest.id AS entityId, COUNT(w) AS countValue FROM ContestWinnerJpaEntity w " +
            "WHERE w.contest.id IN :contestIds GROUP BY w.contest.id"
    )
    fun countGroupedByContestIdIn(@Param("contestIds") contestIds: List<Long>): List<IdCountRow>
}
