package com.example.mykku.report.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.report.adapter.output.persistence.entity.ReportJpaEntity
import com.example.mykku.report.adapter.output.persistence.repository.ReportJpaRepository
import com.example.mykku.report.application.port.output.ReportRepository
import com.example.mykku.report.domain.entity.Report
import com.example.mykku.report.domain.vo.ReportId
import com.example.mykku.report.domain.vo.ReportReason
import com.example.mykku.report.domain.vo.ReportStatus
import com.example.mykku.report.domain.vo.ReportTargetType
import com.example.mykku.report.exception.ReportErrorCode
import com.example.mykku.report.exception.ReportException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("신고 저장소 update - 같은 트랜잭션의 관리 엔티티에 상태·처리 시각만 반영하고 저장값을 다시 읽지 않는다 (BUG-53 현재 동작)")
class ReportRepositoryAdapterUpdateTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var reportRepository: ReportRepository

    @Autowired
    private lateinit var reportJpaRepository: ReportJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("update가 돌려준 신고는 메모리에서 정한 처리 시각을 그대로 담고 createdAt은 저장된 값이다")
    fun `update - 돌려준 신고의 processedAt은 메모리 값 그대로이고 createdAt은 저장값이다`() {
        val report = checkNotNull(reportRepository.findById(ReportId.of(saveStoredReport())))
        report.process(ReportStatus.REJECTED)

        val updated = reportRepository.update(report)

        assertThat(updated.processedAt).isNotNull().isEqualTo(report.processedAt)
        assertThat(updated.createdAt).isEqualTo(STORED_CREATED_AT)
        assertThat(updated.status).isEqualTo(ReportStatus.REJECTED)
        assertThat(updated.id).isEqualTo(report.id)
    }

    @Test
    @DisplayName("행이 없는 신고를 update하면 다른 예외가 아니라 RP001 ReportException이다(지금 HTTP 경로로는 닿지 않는 분기)")
    fun `update - 행이 없으면 RP001 ReportException이다`() {
        val missing = reconstitute(ReportId.of(saveStoredReport() + MISSING_OFFSET))

        val exception = assertThrows<ReportException> { reportRepository.update(missing) }

        assertThat(exception.errorCode).isEqualTo(ReportErrorCode.REPORT_NOT_FOUND)
    }

    @Test
    @DisplayName("id가 없는(저장 전) 신고를 update하면 RP001 ReportException이다")
    fun `update - id가 없으면 RP001 ReportException이다`() {
        val unsaved = Report.create(REPORTER_PK, ReportTargetType.FEED, TARGET_ID, null, ReportReason.SPAM, null)

        val exception = assertThrows<ReportException> { reportRepository.update(unsaved) }

        assertThat(exception.errorCode).isEqualTo(ReportErrorCode.REPORT_NOT_FOUND)
    }

    private fun saveStoredReport(): Long {
        val reporter = createAndSaveMember(memberId = "reporter", email = "reporter@example.com", socialId = "reporter")
        val reportId = reportJpaRepository.save(
            ReportJpaEntity(
                reporterId = reporter.id, targetType = ReportTargetType.FEED, targetId = TARGET_ID,
                reason = ReportReason.SPAM, status = ReportStatus.PENDING
            )
        ).id!!
        jdbcTemplate.update(UPDATE_CREATED_AT, STORED_CREATED_AT, reportId)
        flushAndClear()
        return reportId
    }

    private fun reconstitute(id: ReportId): Report = Report.reconstitute(
        id = id, reporterId = REPORTER_PK, targetType = ReportTargetType.FEED, targetId = TARGET_ID,
        targetMemberId = null, reason = ReportReason.SPAM, detail = null, status = ReportStatus.PENDING,
        processedAt = null, createdAt = STORED_CREATED_AT, updatedAt = STORED_CREATED_AT
    )

    private companion object {
        const val REPORTER_PK = 1L
        const val TARGET_ID = 77L
        const val MISSING_OFFSET = 1000L
        const val UPDATE_CREATED_AT = "UPDATE report SET created_at = ? WHERE id = ?"
        val STORED_CREATED_AT: LocalDateTime = LocalDateTime.of(2001, 2, 1, 10, 0, 0, 120_300_000)
    }
}
