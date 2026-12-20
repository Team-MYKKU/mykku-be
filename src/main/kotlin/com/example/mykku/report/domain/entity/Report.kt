package com.example.mykku.report.domain.entity

import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.time.DomainClock
import com.example.mykku.report.domain.vo.ReportId
import com.example.mykku.report.domain.vo.ReportReason
import com.example.mykku.report.domain.vo.ReportStatus
import com.example.mykku.report.domain.vo.ReportTargetType
import com.example.mykku.report.exception.ReportException
import com.example.mykku.report.policy.ReportLimits
import java.time.LocalDateTime

class Report private constructor(
    val id: ReportId?,
    val reporterPk: Long?,
    val targetType: ReportTargetType,
    val targetId: Long,
    val targetMemberPk: Long?,
    val reason: ReportReason,
    val detail: String?,
    private var _status: ReportStatus,
    private var _processedAt: LocalDateTime?,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {
    val status: ReportStatus
        get() = _status

    val processedAt: LocalDateTime?
        get() = _processedAt

    fun process(newStatus: ReportStatus) {
        if (newStatus == ReportStatus.PENDING) {
            throw ReportException.statusNotProcessable()
        }
        if (_status != ReportStatus.PENDING) {
            throw ReportException.alreadyProcessed()
        }
        _status = newStatus
        _processedAt = DomainClock.now()
    }

    companion object {
        fun create(
            reporterPk: Long,
            targetType: ReportTargetType,
            targetId: Long,
            targetMemberPk: Long?,
            reason: ReportReason,
            detail: String?
        ): Report {
            val trimmedDetail = detail?.trim()?.takeIf { it.isNotEmpty() }
            validateDetail(reason, trimmedDetail)

            val now = DomainClock.now()
            return Report(
                id = null,
                reporterPk = reporterPk,
                targetType = targetType,
                targetId = targetId,
                targetMemberPk = targetMemberPk,
                reason = reason,
                detail = trimmedDetail,
                _status = ReportStatus.PENDING,
                _processedAt = null,
                createdAt = now,
                updatedAt = now
            )
        }

        fun reconstitute(
            id: ReportId,
            reporterPk: Long?,
            targetType: ReportTargetType,
            targetId: Long,
            targetMemberPk: Long?,
            reason: ReportReason,
            detail: String?,
            status: ReportStatus,
            processedAt: LocalDateTime?,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): Report {
            return Report(
                id = id,
                reporterPk = reporterPk,
                targetType = targetType,
                targetId = targetId,
                targetMemberPk = targetMemberPk,
                reason = reason,
                detail = detail,
                _status = status,
                _processedAt = processedAt,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }

        private fun validateDetail(reason: ReportReason, detail: String?) {
            if (reason == ReportReason.ETC && detail == null) {
                throw ReportException.detailRequired()
            }
            if ((detail?.length ?: 0) > ReportLimits.DETAIL_MAX_LENGTH) {
                throw ReportException.detailTooLong()
            }
        }
    }

    fun requireId(): ReportId = requirePersistedId(id, "Report")
}
