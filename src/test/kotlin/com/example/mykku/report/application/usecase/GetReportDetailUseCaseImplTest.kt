package com.example.mykku.report.application.usecase

import com.example.mykku.report.application.dto.GetReportDetailQuery
import com.example.mykku.report.application.dto.ReportResult
import com.example.mykku.report.application.dto.ReportedCommentResult
import com.example.mykku.report.application.dto.ReportedDailyMessageCommentResult
import com.example.mykku.report.application.dto.ReportedFeedResult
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
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mockito.mockingDetails
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("GetReportDetailUseCaseImpl 테스트")
class GetReportDetailUseCaseImplTest {

    private val reportRepository: ReportRepository = mock()
    private val reportResultAssembler: ReportResultAssembler = mock()
    private val reportTargetDetailLoader: ReportTargetDetailLoader = mock()
    private val service = GetReportDetailUseCaseImpl(reportRepository, reportResultAssembler, reportTargetDetailLoader)

    @Test
    @DisplayName("없는 신고는 RP001")
    fun `없는 신고`() {
        whenever(reportRepository.findById(ReportId.of(1L))).thenReturn(null)

        val exception = assertThrows<ReportException> { service.execute(GetReportDetailQuery(1L)) }

        assertThat(exception.errorCode).isEqualTo(ReportErrorCode.REPORT_NOT_FOUND)
    }

    @ParameterizedTest
    @ValueSource(longs = [0L, -1L])
    @DisplayName("0 이하 id는 신고를 조회하지 않고 RP001이다 (BUG-33)")
    fun `0 이하 id`(reportId: Long) {
        val exception = assertThrows<ReportException> { service.execute(GetReportDetailQuery(reportId)) }

        assertThat(exception.errorCode).isEqualTo(ReportErrorCode.REPORT_NOT_FOUND)
        verifyNoInteractions(reportRepository, reportResultAssembler, reportTargetDetailLoader)
    }

    @Test
    @DisplayName("대상이 사라졌으면 예외 없이 targetDeleted가 참이다")
    fun `대상 없음`() {
        val report = report(1L, targetMemberPk = 7L)
        whenever(reportRepository.findById(ReportId.of(1L))).thenReturn(report)
        whenever(reportRepository.findAllByTarget(ReportTargetType.FEED, 10L)).thenReturn(listOf(report))
        whenever(reportResultAssembler.toResults(listOf(report))).thenReturn(listOf(result(1L)))
        whenever(reportTargetDetailLoader.loadFeed(10L)).thenReturn(null)

        val detail = service.execute(GetReportDetailQuery(1L))

        assertThat(detail.targetDeleted).isTrue()
        verify(reportTargetDetailLoader, never()).loadComment(any())
        verify(reportTargetDetailLoader, never()).loadDailyMessageComment(any())
    }

    @Test
    @DisplayName("같은 대상의 다른 신고는 자기 자신을 빼고, 피신고자 누적 수를 함께 준다")
    fun `형제 신고와 누적 수`() {
        val report = report(1L, targetMemberPk = 7L)
        val sibling = report(2L, targetMemberPk = 7L)
        whenever(reportRepository.findById(ReportId.of(1L))).thenReturn(report)
        whenever(reportRepository.findAllByTarget(ReportTargetType.FEED, 10L)).thenReturn(listOf(sibling, report))
        whenever(reportResultAssembler.toResults(listOf(report, sibling))).thenReturn(listOf(result(1L), result(2L)))
        whenever(reportTargetDetailLoader.loadFeed(10L)).thenReturn(feed())
        whenever(reportRepository.countByTargetMemberPk(7L)).thenReturn(5L)

        val detail = service.execute(GetReportDetailQuery(1L))

        assertThat(detail.report.id).isEqualTo(1L)
        assertThat(detail.sameTargetReports.map { it.id }).containsExactly(2L)
        assertThat(detail.targetMemberReportCount).isEqualTo(5L)
        assertThat(detail.targetDeleted).isFalse()
    }

    @Test
    @DisplayName("피신고자가 없으면 누적 수를 조회하지 않고 0이다")
    fun `피신고자 없음`() {
        val report = report(1L, targetMemberPk = null)
        whenever(reportRepository.findById(ReportId.of(1L))).thenReturn(report)
        whenever(reportRepository.findAllByTarget(ReportTargetType.FEED, 10L)).thenReturn(listOf(report))
        whenever(reportResultAssembler.toResults(listOf(report))).thenReturn(listOf(result(1L)))

        val detail = service.execute(GetReportDetailQuery(1L))

        assertThat(detail.targetMemberReportCount).isZero()
        verify(reportRepository, never()).countByTargetMemberPk(any())
    }

    @Test
    @DisplayName("하루덕담 댓글 신고는 하루덕담 댓글만 불러오고 피드·피드 댓글은 조회하지 않는다")
    fun `하루덕담 댓글 대상`() {
        val report = report(1L, targetMemberPk = 7L, targetType = ReportTargetType.DAILY_MESSAGE_COMMENT)
        whenever(reportRepository.findById(ReportId.of(1L))).thenReturn(report)
        whenever(reportRepository.findAllByTarget(ReportTargetType.DAILY_MESSAGE_COMMENT, 10L))
            .thenReturn(listOf(report))
        whenever(reportResultAssembler.toResults(listOf(report))).thenReturn(listOf(result(1L)))
        whenever(reportTargetDetailLoader.loadDailyMessageComment(10L)).thenReturn(dailyMessageComment())

        val detail = service.execute(GetReportDetailQuery(1L))

        assertThat(detail.dailyMessageComment?.content).isEqualTo("덕담 댓글")
        assertThat(detail.targetDeleted).isFalse()
        verify(reportTargetDetailLoader, never()).loadFeed(any())
        verify(reportTargetDetailLoader, never()).loadComment(any())
    }

    @Test
    @DisplayName("피드 댓글 신고는 피드 댓글만 불러오고 피드·하루덕담 댓글은 조회하지 않으며 targetDeleted가 거짓이다")
    fun `피드 댓글 대상`() {
        stubReport(report(1L, targetMemberPk = 7L, targetType = ReportTargetType.FEED_COMMENT))
        whenever(reportTargetDetailLoader.loadComment(10L)).thenReturn(comment())

        val detail = service.execute(GetReportDetailQuery(1L))

        assertThat(detail.comment).isEqualTo(comment())
        assertThat(listOf(detail.feed, detail.dailyMessageComment)).containsOnlyNulls()
        assertThat(detail.targetDeleted).isFalse()
        verify(reportTargetDetailLoader, never()).loadFeed(any())
        verify(reportTargetDetailLoader, never()).loadDailyMessageComment(any())
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(ReportTargetType::class)
    @DisplayName("대상 종류마다 그 종류의 대상만 한 번 불러오고, 대상이 사라졌으면 세 대상이 모두 null이고 targetDeleted가 참이다")
    fun `종류별 대상 없음`(targetType: ReportTargetType) {
        stubReport(report(1L, targetMemberPk = 7L, targetType = targetType))

        val detail = service.execute(GetReportDetailQuery(1L))

        assertThat(listOf(detail.feed, detail.comment, detail.dailyMessageComment)).containsOnlyNulls()
        assertThat(detail.targetDeleted).isTrue()
        assertThat(loadedTargets()).containsExactly(targetType to 10L)
    }

    private fun loadedTargets(): List<Pair<ReportTargetType, Any?>> =
        mockingDetails(reportTargetDetailLoader).invocations
            .map { LOADER_TARGET_TYPES.getValue(it.method.name) to it.arguments.single() }

    private fun stubReport(report: Report) {
        whenever(reportRepository.findById(ReportId.of(1L))).thenReturn(report)
        whenever(reportRepository.findAllByTarget(report.targetType, 10L)).thenReturn(listOf(report))
        whenever(reportResultAssembler.toResults(listOf(report))).thenReturn(listOf(result(report)))
    }

    private fun report(
        id: Long,
        targetMemberPk: Long?,
        targetType: ReportTargetType = ReportTargetType.FEED
    ): Report {
        return Report.reconstitute(
            id = ReportId.of(id),
            reporterPk = 3L,
            targetType = targetType,
            targetId = 10L,
            targetMemberPk = targetMemberPk,
            reason = ReportReason.SPAM,
            detail = null,
            status = ReportStatus.PENDING,
            processedAt = null,
            createdAt = LocalDateTime.now(),
            updatedAt = LocalDateTime.now()
        )
    }

    private fun result(id: Long): ReportResult {
        return ReportResult.from(report(id, targetMemberPk = 7L), "reporter", "author", "신고자", "작성자")
    }

    private fun result(report: Report): ReportResult {
        return ReportResult.from(report, "reporter", "author", "신고자", "작성자")
    }

    private fun dailyMessageComment(): ReportedDailyMessageCommentResult {
        return ReportedDailyMessageCommentResult(10L, "덕담 댓글", 5L, "오늘의 덕담", LocalDate.of(2026, 9, 26))
    }

    private fun comment(): ReportedCommentResult {
        return ReportedCommentResult(10L, "피드 댓글", 5L, "상위 피드")
    }

    private fun feed(): ReportedFeedResult {
        return ReportedFeedResult(10L, "제목", "본문", emptyList(), "게시판", emptyList())
    }

    private companion object {
        val LOADER_TARGET_TYPES = mapOf(
            "loadFeed" to ReportTargetType.FEED,
            "loadComment" to ReportTargetType.FEED_COMMENT,
            "loadDailyMessageComment" to ReportTargetType.DAILY_MESSAGE_COMMENT
        )
    }
}
