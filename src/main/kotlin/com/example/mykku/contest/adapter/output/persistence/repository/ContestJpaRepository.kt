package com.example.mykku.contest.adapter.output.persistence.repository

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.domain.vo.ContestStatusType
import jakarta.persistence.LockModeType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
interface ContestJpaRepository : JpaRepository<ContestJpaEntity, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ContestJpaEntity c WHERE c.id = :id")
    fun findByIdForUpdate(@Param("id") id: Long): ContestJpaEntity?

    fun findByStatusAndExpiredAtAfterAndVisibilityIn(
        status: ContestStatusType,
        dateTime: LocalDateTime,
        visibilities: Collection<ContentVisibility>
    ): List<ContestJpaEntity>

    fun findByExpiredAtAfterOrderByCreatedAtDesc(dateTime: LocalDateTime, pageable: Pageable): Page<ContestJpaEntity>

    fun findByExpiredAtAfterOrderByCreatedAtAsc(dateTime: LocalDateTime, pageable: Pageable): Page<ContestJpaEntity>

    fun findByExpiredAtLessThanEqualOrderByCreatedAtDesc(
        dateTime: LocalDateTime,
        pageable: Pageable
    ): Page<ContestJpaEntity>

    fun findAllByOrderByCreatedAtDesc(pageable: Pageable): Page<ContestJpaEntity>

    fun findByVisibilityInOrderByCreatedAtDesc(
        visibilities: Collection<ContentVisibility>,
        pageable: Pageable
    ): Page<ContestJpaEntity>

    fun findByExpiredAtAfterAndVisibilityInOrderByCreatedAtDesc(
        dateTime: LocalDateTime,
        visibilities: Collection<ContentVisibility>,
        pageable: Pageable
    ): Page<ContestJpaEntity>

    fun findByExpiredAtAfterAndVisibilityInOrderByCreatedAtAsc(
        dateTime: LocalDateTime,
        visibilities: Collection<ContentVisibility>,
        pageable: Pageable
    ): Page<ContestJpaEntity>

    fun findByExpiredAtLessThanEqualAndVisibilityInOrderByCreatedAtDesc(
        dateTime: LocalDateTime,
        visibilities: Collection<ContentVisibility>,
        pageable: Pageable
    ): Page<ContestJpaEntity>

    fun findByStatusAndVisibilityInOrderByIdAsc(
        status: ContestStatusType,
        visibilities: Collection<ContentVisibility>
    ): List<ContestJpaEntity>

    fun findByStatusOrderByCreatedAtDesc(status: ContestStatusType, pageable: Pageable): Page<ContestJpaEntity>

    fun findByExpiredAtLessThanEqualAndStatusNotOrderByCreatedAtDesc(
        dateTime: LocalDateTime,
        status: ContestStatusType,
        pageable: Pageable
    ): Page<ContestJpaEntity>

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = "UPDATE contest SET visibility = :visibility, updated_at = :now WHERE id = :id",
        nativeQuery = true
    )
    fun updateVisibility(
        @Param("id") id: Long,
        @Param("visibility") visibility: String,
        @Param("now") now: LocalDateTime
    ): Int

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM ContestJpaEntity c WHERE c.id = :id")
    fun deleteContestById(@Param("id") id: Long): Int
}
