package com.example.mykku.report.adapter.input.web

import com.example.mykku.member.domain.entity.Member
import com.example.mykku.report.application.dto.CreateReportCommand
import com.example.mykku.report.application.dto.ProcessReportCommand
import com.example.mykku.report.domain.vo.ReportReason
import com.example.mykku.report.domain.vo.ReportStatus
import com.example.mykku.report.domain.vo.ReportTargetType
import com.example.mykku.report.policy.ReportLimits
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size

data class CreateReportRequest(
    @field:NotNull(message = "신고 대상 종류는 필수입니다")
    val targetType: ReportTargetType?,

    @field:NotNull(message = "신고 대상 ID는 필수입니다")
    @field:Positive(message = "신고 대상 ID는 양수여야 합니다")
    val targetId: Long?,

    @field:NotNull(message = "신고 사유는 필수입니다")
    val reason: ReportReason?,

    @field:Size(
        max = ReportLimits.DETAIL_MAX_LENGTH,
        message = "상세 내용은 ${ReportLimits.DETAIL_MAX_LENGTH}자 이하여야 합니다"
    )
    val detail: String? = null
) {
    fun toCommand(member: Member): CreateReportCommand {
        return CreateReportCommand(
            reporterPk = member.id.value,
            targetType = targetType!!,
            targetId = targetId!!,
            reason = reason!!,
            detail = detail,
            scope = member.viewerScope()
        )
    }
}

data class ProcessReportRequest(
    @field:NotNull(message = "처리 상태는 필수입니다")
    val status: ReportStatus?
) {
    fun toCommand(reportId: Long): ProcessReportCommand {
        return ProcessReportCommand(reportId = reportId, status = status!!)
    }
}
