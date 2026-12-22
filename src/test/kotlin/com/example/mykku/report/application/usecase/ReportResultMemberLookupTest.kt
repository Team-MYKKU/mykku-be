package com.example.mykku.report.application.usecase

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.report.application.dto.CreateReportCommand
import com.example.mykku.report.application.dto.ProcessReportCommand
import com.example.mykku.report.application.dto.ReportResult
import com.example.mykku.report.application.port.output.ReportRepository
import com.example.mykku.report.domain.entity.Report
import com.example.mykku.report.domain.vo.ReportId
import com.example.mykku.report.domain.vo.ReportReason
import com.example.mykku.report.domain.vo.ReportStatus
import com.example.mykku.report.domain.vo.ReportTargetType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mockingDetails
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@DisplayName("신고 생성·처리 결과 - save/update가 돌려준 신고로 만들고, 회원은 findByIds 한 번(PK가 없으면 0번)으로 읽는다 (MAINT-55)")
class ReportResultMemberLookupTest {

    private val reportRepository = mock<ReportRepository>()
    private val reportTargetResolver = mock<ReportTargetResolver>()
    private val memberRepository = mock<MemberRepository>()
    private val resolver = ReportResultAssembler(memberRepository)
    private val createService = CreateReportUseCaseImpl(reportRepository, reportTargetResolver, resolver)
    private val processService = ProcessReportUseCaseImpl(reportRepository, resolver)

    @Test
    @DisplayName("생성: 피신고자가 있으면 신고자·피신고자를 findByIds 한 번으로 읽고 결과에 닉네임도 채운다")
    fun `생성 - 피신고자 있음`() {
        stubCreate(targetPk = TARGET_PK)

        val result = createService.execute(CREATE_COMMAND)

        assertThat(lookups()).containsExactly(listOf(REPORTER_PK, TARGET_PK))
        assertThat(memberValues(result)).containsExactly("reporterid", "targetid", "신고자", "작성자", false, false)
        assertSavedSource(result)
    }

    @Test
    @DisplayName("생성: 작성자가 탈퇴한 콘텐츠면 신고자만 한 번 조회하고 targetMemberId는 null이다")
    fun `생성 - 피신고자 탈퇴`() {
        stubCreate(targetPk = null)

        val result = createService.execute(CREATE_COMMAND)

        assertThat(lookups()).containsExactly(listOf(REPORTER_PK))
        assertThat(memberValues(result)).containsExactly("reporterid", null, "신고자", null, false, true)
        assertSavedSource(result)
    }

    @Test
    @DisplayName("생성: 아이디를 정하지 않은 신고자는 reporterMemberId가 null이고 탈퇴로 보지 않는다")
    fun `생성 - 신고자 아이디 없음`() {
        stubCreate(targetPk = TARGET_PK, reporterPk = NO_ID_PK)

        val result = createService.execute(CREATE_COMMAND.copy(reporterPk = NO_ID_PK))

        assertThat(lookups()).containsExactly(listOf(NO_ID_PK, TARGET_PK))
        assertThat(memberValues(result)).containsExactly(null, "targetid", null, "작성자", false, false)
    }

    @Test
    @DisplayName("처리: 신고자·피신고자가 모두 남아 있으면 findByIds 한 번으로 읽는다")
    fun `처리 - 둘 다 있음`() {
        stubProcess(reporterPk = REPORTER_PK, targetPk = TARGET_PK)

        val result = processService.execute(PROCESS_COMMAND)

        assertThat(lookups()).containsExactly(listOf(REPORTER_PK, TARGET_PK))
        assertThat(memberValues(result)).containsExactly("reporterid", "targetid", "신고자", "작성자", false, false)
        assertUpdatedSource(result)
    }

    @Test
    @DisplayName("처리: 피신고자가 탈퇴했으면 신고자만 한 번 조회한다")
    fun `처리 - 피신고자 탈퇴`() {
        stubProcess(reporterPk = REPORTER_PK, targetPk = null)

        val result = processService.execute(PROCESS_COMMAND)

        assertThat(lookups()).containsExactly(listOf(REPORTER_PK))
        assertThat(memberValues(result)).containsExactly("reporterid", null, "신고자", null, false, true)
    }

    @Test
    @DisplayName("처리: 신고자가 탈퇴했으면 피신고자만 한 번 조회한다")
    fun `처리 - 신고자 탈퇴`() {
        stubProcess(reporterPk = null, targetPk = TARGET_PK)

        val result = processService.execute(PROCESS_COMMAND)

        assertThat(lookups()).containsExactly(listOf(TARGET_PK))
        assertThat(memberValues(result)).containsExactly(null, "targetid", null, "작성자", true, false)
    }

    @Test
    @DisplayName("처리: 신고자·피신고자가 모두 탈퇴했으면 회원을 조회하지 않는다")
    fun `처리 - 둘 다 탈퇴`() {
        stubProcess(reporterPk = null, targetPk = null)

        val result = processService.execute(PROCESS_COMMAND)

        assertThat(lookups()).isEmpty()
        assertThat(memberValues(result)).containsExactly(null, null, null, null, true, true)
        assertUpdatedSource(result)
    }

    private fun stubCreate(targetPk: Long?, reporterPk: Long = REPORTER_PK) {
        whenever(reportTargetResolver.resolveAuthorPk(ReportTargetType.FEED, TARGET_ID, ViewerScope.GENERAL))
            .thenReturn(targetPk)
        whenever(reportRepository.existsByReporterPkAndTarget(reporterPk, ReportTargetType.FEED, TARGET_ID))
            .thenReturn(false)
        whenever(reportRepository.save(any())).thenReturn(report(reporterPk, targetPk, ReportStatus.PENDING, null))
        stubMembers()
    }

    private fun stubProcess(reporterPk: Long?, targetPk: Long?) {
        whenever(reportRepository.findByIdForUpdate(ReportId.of(REPORT_ID)))
            .thenReturn(report(reporterPk, targetPk, ReportStatus.PENDING, null))
        whenever(reportRepository.update(any()))
            .thenReturn(report(reporterPk, targetPk, ReportStatus.RESOLVED, UPDATED_PROCESSED_AT))
        stubMembers()
    }

    private fun stubMembers() {
        whenever(memberRepository.findByIds(any())).thenAnswer { invocation ->
            pksOf(invocation.arguments[0]).mapNotNull { MEMBERS[it] }
        }
    }

    private fun lookups(): List<List<Long>> {
        val invocations = mockingDetails(memberRepository).invocations
        assertThat(invocations.map { it.method.name }).allMatch { it == "findByIds" }
        return invocations.map { pksOf(it.arguments[0]) }
    }

    private fun pksOf(argument: Any?): List<Long> = (argument as List<*>).map { (it as MemberPk).value }

    private fun memberValues(result: ReportResult): List<Any?> = listOf(
        result.reporterMemberId,
        result.targetMemberId,
        result.reporterNickname,
        result.targetNickname,
        result.reporterWithdrawn,
        result.targetWithdrawn
    )

    private fun assertSavedSource(result: ReportResult) {
        assertThat(result.id).isEqualTo(REPORT_ID)
        assertThat(result.createdAt).isEqualTo(SAVED_CREATED_AT)
        verify(reportRepository, never()).findById(any())
        verify(reportRepository, never()).findByIdForUpdate(any())
    }

    private fun assertUpdatedSource(result: ReportResult) {
        assertThat(result.status).isEqualTo(ReportStatus.RESOLVED.name)
        assertThat(result.processedAt).isEqualTo(UPDATED_PROCESSED_AT)
        assertThat(result.createdAt).isEqualTo(SAVED_CREATED_AT)
        verify(reportRepository, times(1)).findByIdForUpdate(any())
    }

    private fun report(reporterPk: Long?, targetPk: Long?, status: ReportStatus, processedAt: LocalDateTime?): Report =
        Report.reconstitute(
            id = ReportId.of(REPORT_ID),
            reporterPk = reporterPk,
            targetType = ReportTargetType.FEED,
            targetId = TARGET_ID,
            targetMemberPk = targetPk,
            reason = ReportReason.SPAM,
            detail = null,
            status = status,
            processedAt = processedAt,
            createdAt = SAVED_CREATED_AT,
            updatedAt = SAVED_CREATED_AT
        )

    private companion object {
        const val REPORT_ID = 7L
        const val TARGET_ID = 10L
        const val REPORTER_PK = 1L
        const val TARGET_PK = 2L
        const val NO_ID_PK = 3L
        val SAVED_CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 18, 9, 0, 0, 123_456_789)
        val UPDATED_PROCESSED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 18, 9, 30, 0, 987_654_321)
        val CREATE_COMMAND = CreateReportCommand(
            REPORTER_PK, ReportTargetType.FEED, TARGET_ID, ReportReason.SPAM, null, ViewerScope.GENERAL
        )
        val PROCESS_COMMAND = ProcessReportCommand(REPORT_ID, ReportStatus.RESOLVED)
        val MEMBERS: Map<Long, Member> = mapOf(
            REPORTER_PK to member(REPORTER_PK, "reporterid", "신고자"),
            TARGET_PK to member(TARGET_PK, "targetid", "작성자"),
            NO_ID_PK to member(NO_ID_PK, null, null)
        )

        fun member(pk: Long, memberId: String?, nickname: String?): Member = Member.reconstitute(
            id = pk,
            memberId = memberId,
            nickname = nickname,
            roleId = null,
            profileImage = "",
            provider = SocialProvider.GOOGLE,
            socialId = "social$pk",
            email = "member$pk@example.com",
            password = null,
            emailVerified = false,
            createdAt = SAVED_CREATED_AT
        )
    }
}
