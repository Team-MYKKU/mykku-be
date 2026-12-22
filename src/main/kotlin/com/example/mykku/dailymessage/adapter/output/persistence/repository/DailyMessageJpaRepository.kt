package com.example.mykku.dailymessage.adapter.output.persistence.repository

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.LocalDate
import java.time.LocalDateTime

private const val VISIBLE_UNTIL = "dm.date <= :date AND dm.visibility IN (:visibilities)"

private const val DATE_LOCK_NAME = "CONCAT('daily_message:', :date, ':', LEFT(SHA2(DATABASE(), 256), 16))"

@Repository
interface DailyMessageJpaRepository : JpaRepository<DailyMessageJpaEntity, Long> {
    @Query(
        value = "SELECT dm FROM DailyMessageJpaEntity dm WHERE dm.date <= :date",
        countQuery = "SELECT COUNT(dm) FROM DailyMessageJpaEntity dm WHERE dm.date <= :date"
    )
    fun findByDateBeforeOrEqual(@Param("date") date: LocalDate, pageable: Pageable): Page<DailyMessageJpaEntity>

    @Query(
        value = "SELECT dm FROM DailyMessageJpaEntity dm WHERE $VISIBLE_UNTIL",
        countQuery = "SELECT COUNT(dm) FROM DailyMessageJpaEntity dm WHERE $VISIBLE_UNTIL"
    )
    fun findByDateBeforeOrEqualAndVisibilityIn(
        @Param("date") date: LocalDate,
        @Param("visibilities") visibilities: Set<ContentVisibility>,
        pageable: Pageable
    ): Page<DailyMessageJpaEntity>

    fun existsByVisibilityNotIn(visibilities: Set<ContentVisibility>): Boolean

    fun findAllByDate(date: LocalDate): List<DailyMessageJpaEntity>

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = "UPDATE daily_message SET visibility = :visibility, updated_at = :now WHERE id = :id",
        nativeQuery = true
    )
    fun updateVisibility(
        @Param("id") id: Long,
        @Param("visibility") visibility: String,
        @Param("now") now: LocalDateTime
    ): Int

    @Query(
        value = "SELECT GET_LOCK($DATE_LOCK_NAME, @@SESSION.innodb_lock_wait_timeout)",
        nativeQuery = true
    )
    fun acquireDateLock(@Param("date") date: String): Long?

    @Query(value = "SELECT RELEASE_LOCK($DATE_LOCK_NAME)", nativeQuery = true)
    fun releaseDateLock(@Param("date") date: String): Long?
}
