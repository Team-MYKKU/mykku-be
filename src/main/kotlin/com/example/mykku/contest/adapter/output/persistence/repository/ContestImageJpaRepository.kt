package com.example.mykku.contest.adapter.output.persistence.repository

import com.example.mykku.contest.adapter.output.persistence.entity.ContestImageJpaEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface ContestImageJpaRepository : JpaRepository<ContestImageJpaEntity, Long> {
    fun findByContest_IdIn(contestIds: List<Long>): List<ContestImageJpaEntity>
    fun deleteAllByContest_Id(contestId: Long)
}
