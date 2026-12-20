package com.example.mykku.contest.adapter.output.persistence.repository

import com.example.mykku.contest.adapter.output.persistence.entity.ContestTagJpaEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface ContestTagJpaRepository : JpaRepository<ContestTagJpaEntity, Long> {
    @Query(
        "SELECT t.title FROM ContestTagJpaEntity t LEFT JOIN t.contest c WHERE t.title IN :titles " +
            "AND (c.id IS NULL OR c.visibility = com.example.mykku.common.domain.vo.ContentVisibility.PUBLIC)"
    )
    fun findPublicContestTagTitlesIn(@Param("titles") titles: Collection<String>): List<String>
    fun findByContest_IdIn(contestIds: List<Long>): List<ContestTagJpaEntity>
    fun deleteAllByContest_Id(contestId: Long)
}
