package com.example.mykku.report.application.usecase

import com.example.mykku.report.application.dto.GetReportDetailQuery
import com.example.mykku.report.application.dto.ReportDetailResult
import com.example.mykku.report.application.dto.ReportedCommentResult
import com.example.mykku.report.application.dto.ReportedDailyMessageCommentResult
import com.example.mykku.report.application.dto.ReportedFeedResult
import com.example.mykku.report.application.port.input.GetReportDetailUseCase
import com.example.mykku.report.application.port.output.ReportRepository
import com.example.mykku.report.domain.entity.Report
import com.example.mykku.report.domain.vo.ReportId
import com.example.mykku.report.domain.vo.ReportTargetType
import com.example.mykku.report.exception.ReportException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class GetReportDetailUseCaseImpl(
    private val reportRepository: ReportRepository,
    private val reportResultAssembler: ReportResultAssembler,
    private val reportTargetDetailLoader: ReportTargetDetailLoader
) : GetReportDetailUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: GetReportDetailQuery): ReportDetailResult {
        val report = findReport(query.reportId)
        val siblings = reportRepository.findAllByTarget(report.targetType, report.targetId)
            .filter { it.id != report.id }
        val results = reportResultAssembler.toResults(listOf(report) + siblings)
        val reportResult = results.first()
        val target = loadTarget(report)
        return ReportDetailResult(
            report = reportResult,
            feed = target.feed,
            comment = target.comment,
            dailyMessageComment = target.dailyMessageComment,
            sameTargetReports = results.drop(1),
            targetMemberReportCount = report.targetMemberPk?.let { reportRepository.countByTargetMemberPk(it) } ?: 0
        )
    }

    private fun findReport(reportId: Long): Report {
        if (reportId <= 0) throw ReportException.reportNotFound()
        return reportRepository.findById(ReportId.of(reportId)) ?: throw ReportException.reportNotFound()
    }

    private fun loadTarget(report: Report): ReportedTarget = when (report.targetType) {
        ReportTargetType.FEED -> ReportedTarget(feed = reportTargetDetailLoader.loadFeed(report.targetId))
        ReportTargetType.FEED_COMMENT -> ReportedTarget(comment = reportTargetDetailLoader.loadComment(report.targetId))
        ReportTargetType.DAILY_MESSAGE_COMMENT ->
            ReportedTarget(dailyMessageComment = reportTargetDetailLoader.loadDailyMessageComment(report.targetId))
    }

    private class ReportedTarget(
        val feed: ReportedFeedResult? = null,
        val comment: ReportedCommentResult? = null,
        val dailyMessageComment: ReportedDailyMessageCommentResult? = null
    )
}
