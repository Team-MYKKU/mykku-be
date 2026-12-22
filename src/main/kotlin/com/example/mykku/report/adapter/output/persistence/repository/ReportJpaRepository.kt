package com.example.mykku.report.adapter.output.persistence.repository

import com.example.mykku.report.adapter.output.persistence.entity.ReportJpaEntity
import com.example.mykku.report.domain.vo.ReportStatus
import com.example.mykku.report.domain.vo.ReportTargetType
import jakarta.persistence.LockModeType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface ReportJpaRepository : JpaRepository<ReportJpaEntity, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ReportJpaEntity r WHERE r.id = :id")
    fun findByIdForUpdate(@Param("id") id: Long): ReportJpaEntity?

    fun existsByReporterPkAndTargetTypeAndTargetId(
        reporterPk: Long,
        targetType: ReportTargetType,
        targetId: Long
    ): Boolean

    fun findAllByStatusOrderByCreatedAtDesc(status: ReportStatus, pageable: Pageable): Page<ReportJpaEntity>

    fun findAllByOrderByCreatedAtDesc(pageable: Pageable): Page<ReportJpaEntity>

    fun findAllByTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(
        targetType: ReportTargetType,
        targetId: Long
    ): List<ReportJpaEntity>

    fun countByTargetMemberPk(targetMemberPk: Long): Long
}
