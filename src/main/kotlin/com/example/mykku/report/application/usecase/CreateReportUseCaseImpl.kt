package com.example.mykku.report.application.usecase

import com.example.mykku.report.application.dto.CreateReportCommand
import com.example.mykku.report.application.dto.ReportResult
import com.example.mykku.report.application.port.input.CreateReportUseCase
import com.example.mykku.report.application.port.output.ReportRepository
import com.example.mykku.report.domain.entity.Report
import com.example.mykku.report.exception.ReportException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class CreateReportUseCaseImpl(
    private val reportRepository: ReportRepository,
    private val reportTargetResolver: ReportTargetResolver,
    private val reportResultAssembler: ReportResultAssembler
) : CreateReportUseCase {

    override fun execute(command: CreateReportCommand): ReportResult {
        val targetMemberPk =
            reportTargetResolver.resolveAuthorPk(command.targetType, command.targetId, command.scope.requireViewer())
        validateReportable(command, targetMemberPk)

        val saved = reportRepository.save(newReport(command, targetMemberPk))

        return reportResultAssembler.toResults(listOf(saved)).single()
    }

    private fun validateReportable(command: CreateReportCommand, targetMemberPk: Long?) {
        if (targetMemberPk != null && targetMemberPk == command.reporterPk) {
            throw ReportException.cannotReportOwnContent()
        }
        val alreadyReported = reportRepository.existsByReporterPkAndTarget(
            reporterPk = command.reporterPk,
            targetType = command.targetType,
            targetId = command.targetId
        )
        if (alreadyReported) {
            throw ReportException.alreadyReported()
        }
    }

    private fun newReport(command: CreateReportCommand, targetMemberPk: Long?): Report {
        return Report.create(
            reporterPk = command.reporterPk,
            targetType = command.targetType,
            targetId = command.targetId,
            targetMemberPk = targetMemberPk,
            reason = command.reason,
            detail = command.detail
        )
    }
}
