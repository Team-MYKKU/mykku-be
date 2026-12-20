package com.example.mykku.report.application.usecase

import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.report.application.dto.ReportMemberSummary
import com.example.mykku.report.application.dto.ReportResult
import com.example.mykku.report.domain.entity.Report
import org.springframework.stereotype.Component

@Component
class ReportResultAssembler(
    private val memberRepository: MemberRepository
) {

    fun toResults(reports: List<Report>): List<ReportResult> {
        val members = resolveSummaries(reports.mapNotNull { it.reporterPk } + reports.mapNotNull { it.targetMemberPk })
        return reports.map { toResult(it, members) }
    }

    private fun resolveSummaries(memberPks: List<Long>): Map<Long, ReportMemberSummary> {
        val distinctPks = memberPks.distinct().map { MemberPk.of(it) }
        if (distinctPks.isEmpty()) return emptyMap()
        return memberRepository.findByIds(distinctPks)
            .associate { it.id.value to ReportMemberSummary(it.memberId, it.nickname) }
    }

    private fun toResult(report: Report, members: Map<Long, ReportMemberSummary>): ReportResult {
        val reporter = report.reporterPk?.let { members[it] }
        val target = report.targetMemberPk?.let { members[it] }
        return ReportResult.from(
            report = report,
            reporterMemberId = reporter?.memberId,
            targetMemberId = target?.memberId,
            reporterNickname = reporter?.nickname,
            targetNickname = target?.nickname
        )
    }
}
